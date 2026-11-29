//! Rendering and events.
//!
//! Screens are plain functions that return HTML strings (see `ui`). Each redraw builds the new HTML,
//! then *morphs* the live page into it: only changed attributes and text are touched, so a focused
//! text field, the iPhone keyboard, scroll positions and running animations all survive redraws.
//! Clicks are handled with one listener on the document that looks for `data-act`.

use crate::app::{with, with_mut};
use crate::browser::{document, now_ms, set_timeout, window};
use std::cell::{Cell, RefCell};
use wasm_bindgen::prelude::*;
use wasm_bindgen::JsCast;
use web_sys::{Element, HtmlInputElement, HtmlTemplateElement, Node};

thread_local! {
    static QUEUED: Cell<bool> = const { Cell::new(false) };
    static LAST_HTML: RefCell<String> = const { RefCell::new(String::new()) };
    static LAST_THEME: RefCell<String> = const { RefCell::new(String::new()) };
    /// A finger on the clock dial: (pointer id, start x, start y, has it moved enough to be a drag).
    static DIAL_DRAG: Cell<Option<(i32, f64, f64, bool)>> = const { Cell::new(None) };
    /// The click that follows a dial drag is not a tap.
    static SKIP_DIAL_CLICK: Cell<bool> = const { Cell::new(false) };
    static WHEEL_GEN: Cell<u32> = const { Cell::new(0) };
    static LAST_WHEEL_SCROLL: Cell<i64> = const { Cell::new(0) };
}

pub fn request_render() {
    if QUEUED.with(|q| q.replace(true)) {
        return;
    }
    let cb = Closure::once_into_js(|| {
        QUEUED.with(|q| q.set(false));
        render();
    });
    set_timeout(cb.unchecked_ref(), 0);
}

pub fn render() {
    let desktop = is_desktop();
    with_mut(|a| a.ui.desktop = desktop);
    let html = crate::ui::render_app();
    let same = LAST_HTML.with(|l| *l.borrow() == html);
    if !same {
        if let Some(root) = document().get_element_by_id("app") {
            let tpl: HtmlTemplateElement = document().create_element("template").unwrap().unchecked_into();
            tpl.set_inner_html(&html);
            morph_children(&root, &tpl.content());
        }
        LAST_HTML.with(|l| *l.borrow_mut() = html);
    }
    after_render();
}

fn after_render() {
    crate::features::break_tick();
    let (theme_id, dark_setting, overlay) = with(|a| (a.repo.data.prefs.theme.clone(), a.repo.data.settings.dark_mode, a.ui.clock.is_some() || a.ui.plans.is_some() || a.ui.show_phrase.is_some() || a.ui.ocr.is_some() || (a.ui.account.is_some() && a.repo.data.me.is_some()) || a.ui.editor.is_some() || a.ui.comparing.is_some() || a.ui.confirm.is_some() || a.ui.carpool.is_some()));
    let t = crate::themes::parse(&theme_id, dark_setting);
    let changed = LAST_THEME.with(|l| *l.borrow() != t.spec());
    if let Some(html) = document().document_element() {
        if changed {
            let _ = html.set_attribute("data-theme", if t.dark() { "dark" } else { "light" });
            let _ = html.set_attribute("data-style", t.style.id);
            let _ = html.set_attribute("style", &crate::themes::css(&t));
            if let Ok(Some(meta)) = document().query_selector("meta[name=theme-color]") {
                let _ = meta.set_attribute("content", t.bg());
            }
            LAST_THEME.with(|l| *l.borrow_mut() = t.spec());
        }
        let _ = if overlay { html.class_list().add_1("lock") } else { html.class_list().remove_1("lock") };
    }
    // Lists and clock wheels scroll their selected item to the middle (inside their own box only),
    // except a wheel the finger has only just let go of: it is already where it should be.
    let wheel_busy = now_ms() - LAST_WHEEL_SCROLL.with(|c| c.get()) < 600;
    if let Ok(list) = document().query_selector_all("[data-scroll-once]") {
        for i in 0..list.length() {
            let Some(sel) = list.item(i).and_then(|n| n.dyn_into::<Element>().ok()) else { continue };
            sel.remove_attribute("data-scroll-once").ok();
            if let Some(parent) = sel.parent_element() {
                if wheel_busy && parent.class_list().contains("wheel") {
                    continue;
                }
                let (top, h) = (sel.get_bounding_client_rect().top(), sel.get_bounding_client_rect().height());
                let (ptop, ph) = (parent.get_bounding_client_rect().top(), parent.get_bounding_client_rect().height());
                let target = parent.scroll_top() as f64 + (top - ptop) - (ph - h) / 2.0;
                parent.set_scroll_top(target.max(0.0) as i32);
            }
        }
    }
    if let Ok(list) = document().query_selector_all(".wheel") {
        for i in 0..list.length() {
            if let Some(w) = list.item(i).and_then(|n| n.dyn_into::<Element>().ok()) {
                wheel_look(&w);
            }
        }
    }
}

// ---- clock wheels and dial ----------------------------------------------------------------------

fn items_of(wheel: &Element) -> Vec<Element> {
    let Ok(list) = wheel.query_selector_all(".wheel-item") else { return vec![] };
    (0..list.length()).filter_map(|i| list.item(i)).filter_map(|n| n.dyn_into::<Element>().ok()).collect()
}

/// The iPhone's wheel look: rows curve away and fade the further they are from the band.
fn wheel_look(wheel: &Element) {
    let r = wheel.get_bounding_client_rect();
    let centre = r.top() + r.height() / 2.0;
    for it in items_of(wheel) {
        let ir = it.get_bounding_client_rect();
        let h = ir.height().max(1.0);
        let d = (ir.top() + h / 2.0 - centre) / h;
        if d.abs() < 7.0 {
            let c = d.clamp(-4.5, 4.5);
            let style = format!(
                "transform:perspective(420px) rotateX({:.1}deg) scale({:.3});opacity:{:.2}",
                -c * 19.0,
                1.0 - c.abs() * 0.035,
                (1.0 - d.abs() * 0.24).max(0.12)
            );
            if it.get_attribute("style").as_deref() != Some(style.as_str()) {
                let _ = it.set_attribute("style", &style);
            }
        } else if it.has_attribute("style") {
            let _ = it.remove_attribute("style");
        }
    }
}

/// A wheel came to rest: pick the row in the band. Looping wheels hop back to their middle copy
/// (the copies look the same, so nothing seems to move), so they never run out.
fn wheel_settle(wheel: &Element) {
    let items = items_of(wheel);
    if items.is_empty() {
        return;
    }
    let r = wheel.get_bounding_client_rect();
    let centre = r.top() + r.height() / 2.0;
    let dist = |e: &Element| {
        let ir = e.get_bounding_client_rect();
        (ir.top() + ir.height() / 2.0 - centre).abs()
    };
    let mut idx = (0..items.len()).min_by(|&a, &b| dist(&items[a]).total_cmp(&dist(&items[b]))).unwrap_or(0);
    let n: usize = wheel.get_attribute("data-loop").and_then(|v| v.parse().ok()).unwrap_or(0);
    let item_h = items[0].get_bounding_client_rect().height();
    if n > 0 {
        let middle = crate::ui::clock::WHEEL_COPIES / 2;
        let copy = idx / n;
        if copy != middle {
            let shift = (middle as f64 - copy as f64) * n as f64 * item_h;
            wheel.set_scroll_top((wheel.scroll_top() as f64 + shift).round() as i32);
            idx = idx % n + middle * n;
        }
    }
    let el = &items[idx.min(items.len() - 1)];
    if el.has_attribute("disabled") {
        // Not allowed (outside shift hours): roll back to the chosen row.
        if let Some(on) = items.iter().filter(|e| e.class_list().contains("on")).min_by(|a, b| dist(a).total_cmp(&dist(b))) {
            let ir = on.get_bounding_client_rect();
            let opts = web_sys::ScrollToOptions::new();
            opts.set_top(wheel.scroll_top() as f64 + (ir.top() + ir.height() / 2.0 - centre));
            opts.set_behavior(web_sys::ScrollBehavior::Smooth);
            wheel.scroll_to_with_scroll_to_options(&opts);
        }
        return;
    }
    if !el.class_list().contains("on") {
        let act = el.get_attribute("data-act").unwrap_or_default();
        let arg = el.get_attribute("data-arg").unwrap_or_default();
        crate::actions::click(&act, &arg);
        request_render();
    }
}

fn on_wheel_scroll(wheel: Element) {
    wheel_look(&wheel);
    LAST_WHEEL_SCROLL.with(|c| c.set(now_ms()));
    let gen = WHEEL_GEN.with(|g| {
        let v = g.get().wrapping_add(1);
        g.set(v);
        v
    });
    let cb = Closure::once_into_js(move || {
        if WHEEL_GEN.with(|g| g.get()) == gen {
            wheel_settle(&wheel);
        }
    });
    set_timeout(cb.unchecked_ref(), 140);
}

/// Where a finger is on the dial: degrees clockwise from 12, and whether it is on the inner ring.
fn dial_angle(dial: &Element, x: f64, y: f64) -> (f64, bool) {
    let r = dial.get_bounding_client_rect();
    let (dx, dy) = (x - (r.left() + r.width() / 2.0), y - (r.top() + r.height() / 2.0));
    let deg = dx.atan2(-dy).to_degrees();
    (deg, (dx * dx + dy * dy).sqrt() < r.width() * 0.33)
}

fn install_clock_listeners(doc: &web_sys::EventTarget) {
    listen(doc, "pointerdown", |e| {
        SKIP_DIAL_CLICK.with(|c| c.set(false));
        let Some(p) = e.dyn_ref::<web_sys::PointerEvent>() else { return };
        if closest_with(e.target(), "data-dial").is_some() {
            DIAL_DRAG.with(|d| d.set(Some((p.pointer_id(), p.client_x() as f64, p.client_y() as f64, false))));
        }
    });
    listen(doc, "pointermove", |e| {
        let Some(p) = e.dyn_ref::<web_sys::PointerEvent>() else { return };
        let Some((id, sx, sy, moved)) = DIAL_DRAG.with(|d| d.get()) else { return };
        if id != p.pointer_id() {
            return;
        }
        let (x, y) = (p.client_x() as f64, p.client_y() as f64);
        if !moved && (x - sx).hypot(y - sy) < 8.0 {
            return;
        }
        DIAL_DRAG.with(|d| d.set(Some((id, sx, sy, true))));
        let Ok(Some(dial)) = document().query_selector("[data-dial]") else { return };
        let (deg, inner) = dial_angle(&dial, x, y);
        crate::features::dial_touch(deg, inner, false);
        request_render();
    });
    let up = |e: web_sys::Event| {
        let Some(p) = e.dyn_ref::<web_sys::PointerEvent>() else { return };
        let Some((id, _, _, moved)) = DIAL_DRAG.with(|d| d.get()) else { return };
        if id != p.pointer_id() {
            return;
        }
        DIAL_DRAG.with(|d| d.set(None));
        if moved && e.type_() == "pointerup" {
            SKIP_DIAL_CLICK.with(|c| c.set(true));
            if let Ok(Some(dial)) = document().query_selector("[data-dial]") {
                let (deg, inner) = dial_angle(&dial, p.client_x() as f64, p.client_y() as f64);
                crate::features::dial_touch(deg, inner, true);
                request_render();
            }
        }
    };
    listen(doc, "pointerup", up);
    listen(doc, "pointercancel", up);
    // Scroll events don't bubble: catch them on the way down.
    let cb = Closure::<dyn FnMut(web_sys::Event)>::new(|e: web_sys::Event| {
        if let Some(el) = e.target().and_then(|t| t.dyn_into::<Element>().ok()) {
            if el.class_list().contains("wheel") {
                on_wheel_scroll(el);
            }
        }
    });
    let _ = doc.add_event_listener_with_callback_and_bool("scroll", cb.as_ref().unchecked_ref(), true);
    cb.forget();
}


/// "#inbox" in the address (from a notification tap) opens the inbox.
pub fn open_from_hash() {
    let hash = window().location().hash().unwrap_or_default();
    if hash == "#inbox" {
        let desktop = is_desktop();
        crate::actions::click(if desktop { "side" } else { "nav" }, "inbox");
        if let Ok(h) = window().history() {
            let _ = h.replace_state_with_url(&JsValue::NULL, "", Some("#"));
        }
    }
}

pub fn is_desktop() -> bool {
    window().match_media("(min-width: 900px)").ok().flatten().map(|m| m.matches()).unwrap_or(false)
}

// ---- morphing -------------------------------------------------------------------------------

fn children(n: &Node) -> Vec<Node> {
    let list = n.child_nodes();
    (0..list.length()).filter_map(|i| list.item(i)).collect()
}

fn same_kind(a: &Node, b: &Node) -> bool {
    if a.node_type() != b.node_type() {
        return false;
    }
    match (a.dyn_ref::<Element>(), b.dyn_ref::<Element>()) {
        (Some(x), Some(y)) => x.tag_name() == y.tag_name() && x.get_attribute("data-key") == y.get_attribute("data-key"),
        _ => true,
    }
}

fn morph_children(old: &Node, new: &Node) {
    let olds = children(old);
    let news = children(new);
    for (i, n) in news.iter().enumerate() {
        match olds.get(i) {
            Some(o) if same_kind(o, n) => patch(o, n),
            Some(o) => {
                let _ = old.replace_child(n, o);
            }
            None => {
                let _ = old.append_child(n);
            }
        }
    }
    for o in olds.iter().skip(news.len()) {
        let _ = old.remove_child(o);
    }
}

fn patch(old: &Node, new: &Node) {
    let (Some(oe), Some(ne)) = (old.dyn_ref::<Element>(), new.dyn_ref::<Element>()) else {
        if old.node_value() != new.node_value() {
            old.set_node_value(new.node_value().as_deref());
        }
        return;
    };
    let attrs = ne.attributes();
    for i in 0..attrs.length() {
        if let Some(a) = attrs.item(i) {
            let (name, value) = (a.name(), a.value());
            if oe.get_attribute(&name).as_deref() != Some(value.as_str()) {
                let _ = oe.set_attribute(&name, &value);
            }
        }
    }
    let old_attrs = oe.attributes();
    let stale: Vec<String> = (0..old_attrs.length())
        .filter_map(|i| old_attrs.item(i))
        .map(|a| a.name())
        .filter(|n| !ne.has_attribute(n))
        .collect();
    for n in stale {
        let _ = oe.remove_attribute(&n);
    }
    if let Some(input) = oe.dyn_ref::<HtmlInputElement>() {
        let focused = document().active_element().map(|f| f == *oe).unwrap_or(false);
        let want = ne.get_attribute("value").unwrap_or_default();
        if !focused && input.value() != want {
            input.set_value(&want);
        }
        input.set_checked(ne.has_attribute("checked"));
    }
    morph_children(old, new);
}

// ---- events ---------------------------------------------------------------------------------

fn closest_with(target: Option<web_sys::EventTarget>, attr: &str) -> Option<Element> {
    let el: Element = target?.dyn_into::<Node>().ok().and_then(|n| {
        if n.node_type() == Node::ELEMENT_NODE {
            n.dyn_into::<Element>().ok()
        } else {
            n.parent_element()
        }
    })?;
    el.closest(&format!("[{attr}]")).ok().flatten()
}

fn listen(target: &web_sys::EventTarget, event: &str, f: impl FnMut(web_sys::Event) + 'static) {
    let cb = Closure::<dyn FnMut(web_sys::Event)>::new(f);
    let _ = target.add_event_listener_with_callback(event, cb.as_ref().unchecked_ref());
    cb.forget();
}

pub fn install_listeners() {
    let doc: web_sys::EventTarget = document().into();
    install_clock_listeners(&doc);
    listen(&doc, "click", |e| {
        if SKIP_DIAL_CLICK.with(|c| c.replace(false)) && closest_with(e.target(), "data-dial").is_some() {
            return;
        }
        if let Some(el) = closest_with(e.target(), "data-act") {
            if el.has_attribute("disabled") {
                return;
            }
            let act = el.get_attribute("data-act").unwrap_or_default();
            let arg = el.get_attribute("data-arg").unwrap_or_default();
            e.prevent_default();
            crate::actions::click(&act, &arg);
            request_render();
        }
    });
    listen(&doc, "input", |e| {
        if let Some(el) = closest_with(e.target(), "data-input") {
            let name = el.get_attribute("data-input").unwrap_or_default();
            let value = el.dyn_ref::<HtmlInputElement>().map(|i| i.value()).unwrap_or_default();
            if crate::actions::input(&name, &value) {
                request_render();
            }
        }
    });
    listen(&doc, "change", |e| {
        if let Some(el) = closest_with(e.target(), "data-change") {
            let name = el.get_attribute("data-change").unwrap_or_default();
            let input = el.dyn_ref::<HtmlInputElement>();
            // Inputs and selects both have `value`.
            let value = js_sys::Reflect::get(&el, &"value".into()).ok().and_then(|v| v.as_string()).unwrap_or_default();
            let checked = input.map(|i| i.checked()).unwrap_or(false);
            crate::actions::change(&name, &value, checked);
            request_render();
        }
    });
    listen(&doc, "keydown", |e| {
        let Some(k) = e.dyn_ref::<web_sys::KeyboardEvent>() else { return };
        if k.key() == "Enter" {
            if let Some(el) = closest_with(e.target(), "data-enter") {
                let act = el.get_attribute("data-enter").unwrap_or_default();
                e.prevent_default();
                crate::actions::click(&act, "");
                request_render();
            }
        } else if k.key() == "Escape" {
            crate::actions::click("close-overlay", "");
            request_render();
        }
    });
    let win: web_sys::EventTarget = window().into();
    listen(&win, "popstate", |_| {
        crate::actions::history_back();
        request_render();
    });
    listen(&win, "resize", |_| {
        let d = is_desktop();
        if with(|a| a.ui.desktop) != d {
            request_render();
        }
    });
    listen(&win, "online", |_| crate::sync::wake_up());
    // A tapped notification asks the open page to show the inbox (see glue.js / sw.js).
    listen(&win, "hashchange", |_| {
        open_from_hash();
        request_render();
    });
    listen(&doc, "visibilitychange", |_| {
        if document().visibility_state() == web_sys::VisibilityState::Visible {
            crate::sync::start();
            crate::push::on_signed_in();
            request_render();
        } else {
            crate::sync::stop();
        }
    });
    // A break timer counts every second.
    let fast = Closure::<dyn FnMut()>::new(|| {
        if with(|a| a.repo.data.break_state.is_some()) {
            request_render();
        }
    });
    let _ = window().set_interval_with_callback_and_timeout_and_arguments_0(fast.as_ref().unchecked_ref(), 1_000);
    fast.forget();
    // Countdowns stay live, like Android's rememberNow().
    let tick = Closure::<dyn FnMut()>::new(request_render);
    let _ = window().set_interval_with_callback_and_timeout_and_arguments_0(tick.as_ref().unchecked_ref(), 5_000);
    tick.forget();
}
