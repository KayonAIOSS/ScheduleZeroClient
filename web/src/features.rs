//! Taps for the newer features: the clock panel, breaks, accounts and profile, nicknames, themes,
//! pay rate and the schedule photo import. `actions.rs` hands anything it doesn't know to `click`.

use crate::app::{self, with, with_mut, AccountForm, ClockPicker, ClockTarget, DebtForm, EditMode, OcrDay, OcrSheet};
use crate::browser::{self, local_now, local_to_ms, now_ms};
use crate::model::{work_time, BreakState, DayPlan};
use crate::sync;
use crate::time::{Day, LocalTime};
use serde_json::json;
use wasm_bindgen_futures::spawn_local;

// ---- colours ---------------------------------------------------------------------------------

/// Hue 0..360, saturation 0..100, value 0..100 -> "#RRGGBB".
pub fn hsv_hex(h: f64, s: f64, v: f64) -> String {
    let (s, v) = (s.clamp(0.0, 100.0) / 100.0, v.clamp(0.0, 100.0) / 100.0);
    let c = v * s;
    let hp = (h.rem_euclid(360.0)) / 60.0;
    let x = c * (1.0 - (hp % 2.0 - 1.0).abs());
    let (r, g, b) = match hp as u32 {
        0 => (c, x, 0.0),
        1 => (x, c, 0.0),
        2 => (0.0, c, x),
        3 => (0.0, x, c),
        4 => (x, 0.0, c),
        _ => (c, 0.0, x),
    };
    let m = v - c;
    let to = |u: f64| ((u + m) * 255.0).round().clamp(0.0, 255.0) as u8;
    format!("#{:02X}{:02X}{:02X}", to(r), to(g), to(b))
}

/// "#RRGGBB" -> (hue, saturation, value), each as above.
pub fn hex_hsv(hex: &str) -> (f64, f64, f64) {
    let h = hex.trim_start_matches('#');
    let p = |i: usize| u8::from_str_radix(h.get(i..i + 2).unwrap_or("00"), 16).unwrap_or(0) as f64 / 255.0;
    let (r, g, b) = (p(0), p(2), p(4));
    let (max, min) = (r.max(g).max(b), r.min(g).min(b));
    let d = max - min;
    let hue = if d == 0.0 {
        0.0
    } else if max == r {
        60.0 * ((g - b) / d).rem_euclid(6.0)
    } else if max == g {
        60.0 * ((b - r) / d + 2.0)
    } else {
        60.0 * ((r - g) / d + 4.0)
    };
    (hue, if max == 0.0 { 0.0 } else { d / max * 100.0 }, max * 100.0)
}

impl AccountForm {
    /// The main colour: always at full brightness, so at least one of red/green/blue is 255.
    pub fn color(&self) -> String {
        hsv_hex(self.hue, self.sat, 100.0)
    }
    pub fn accent(&self) -> String {
        if self.accent_custom { hsv_hex(self.acc_hue, self.acc_sat, self.acc_val) } else { self.color() }
    }
}

// ---- clock panel -----------------------------------------------------------------------------

/// Work-day minutes (300..1560) <-> a clock time.
pub fn work_to_clock(m: i32) -> (u32, u32) {
    (((m / 60) % 24) as u32, (m % 60) as u32)
}

/// Clock times before 5 AM belong to the night after the work day (up to 2 AM).
pub fn clock_to_work(h: u32, m: u32) -> i32 {
    let base = if h < 5 { h + 24 } else { h };
    (base * 60 + m) as i32
}

/// Allowed for a shift time: 5:00 AM .. 2:00 AM.
pub fn work_ok(h: u32, m: u32) -> bool {
    let w = clock_to_work(h, m);
    (work_time::MIN..=work_time::MAX).contains(&w)
}

pub fn open_clock(target: ClockTarget) {
    let (minutes_of_day, work_range) = with(|a| {
        let d = &a.repo.data;
        match target {
            ClockTarget::EditorStart => (a.ui.editor.as_ref().map(|e| e.start).unwrap_or(960), true),
            ClockTarget::EditorEnd => (a.ui.editor.as_ref().map(|e| e.end).unwrap_or(1440), true),
            ClockTarget::WeeklyPrompt => (d.settings.weekly_prompt_minutes, false),
            ClockTarget::BreakStart => {
                let n = local_now();
                ((n.hour() * 60 + n.minute()) as i32, false)
            }
            ClockTarget::OcrStart(i) => (a.ui.ocr.as_ref().and_then(|o| o.days.get(i)).map(|x| x.start).unwrap_or(960), true),
            ClockTarget::OcrEnd(i) => (a.ui.ocr.as_ref().and_then(|o| o.days.get(i)).map(|x| x.end).unwrap_or(1440), true),
            // Clocking in or out: starts at the time now.
            ClockTarget::ClockIn(_) | ClockTarget::ClockOut(_) => {
                let n = local_now();
                let (h, m) = (n.hour() as u32, n.minute() as u32);
                if work_ok(h, m) { (clock_to_work(h, m), true) } else { ((h * 60 + m) as i32, true) }
            }
        }
    });
    let (hour, minute) = work_to_clock(minutes_of_day);
    let hand = ((hour % 12) * 30) as f64;
    with_mut(|a| a.ui.clock = Some(ClockPicker { target, hour, minute, minutes_phase: false, work_range, hand }));
}

/// Where the dial hand points (degrees from 12 o'clock) for the current phase.
fn hand_target(c: &ClockPicker) -> f64 {
    if c.minutes_phase { (c.minute * 6) as f64 } else { ((c.hour % 12) * 30) as f64 }
}

fn clock(f: impl FnOnce(&mut ClockPicker)) {
    with_mut(|a| {
        if let Some(c) = a.ui.clock.as_mut() {
            f(c);
            // Turn the hand the short way round (so 11 -> 12 doesn't spin backwards past 6).
            let want = hand_target(c);
            let mut d = (want - c.hand) % 360.0;
            if d > 180.0 {
                d -= 360.0;
            } else if d < -180.0 {
                d += 360.0;
            }
            c.hand += d;
        }
    });
}

/// A touch or drag on the dial. `deg` is clockwise from 12 o'clock, `inner` is true near the
/// centre (24-hour inner ring), `done` when the finger lifts.
pub fn dial_touch(deg: f64, inner: bool, done: bool) {
    let use24 = with(|a| a.repo.data.settings.use24h);
    let deg = deg.rem_euclid(360.0);
    clock(|c| {
        if c.minutes_phase {
            let m = ((deg / 6.0).round() as u32) % 60;
            if !c.work_range || work_ok(c.hour, m) {
                c.minute = m;
            }
            return;
        }
        let i = ((deg / 30.0).round() as u32) % 12;
        let h = if use24 {
            if inner { if i == 0 { 0 } else { i + 12 } } else if i == 0 { 12 } else { i }
        } else {
            i + if c.hour >= 12 { 12 } else { 0 }
        };
        if !c.work_range || work_ok(h, 0) || work_ok(h, 59) {
            c.hour = h;
            if c.work_range && !work_ok(h, c.minute) {
                c.minute = if work_ok(h, 0) { 0 } else { 59 };
            }
        }
        if done {
            c.minutes_phase = true;
        }
    });
}

fn finish_clock() {
    let Some(c) = with_mut(|a| a.ui.clock.take()) else { return };
    let (h, m) = (c.hour, c.minute);
    match c.target {
        ClockTarget::EditorStart | ClockTarget::EditorEnd => with_mut(|a| {
            if let Some(ed) = a.ui.editor.as_mut() {
                let w = clock_to_work(h, m);
                if c.target == ClockTarget::EditorStart {
                    let len = (ed.end - ed.start).max(work_time::STEP);
                    ed.start = w.min(work_time::MAX - work_time::STEP);
                    if ed.end <= ed.start {
                        ed.end = (ed.start + len).min(work_time::MAX);
                    }
                } else {
                    ed.end = w.max(ed.start + 5);
                }
            }
        }),
        ClockTarget::OcrStart(i) | ClockTarget::OcrEnd(i) => with_mut(|a| {
            if let Some(d) = a.ui.ocr.as_mut().and_then(|o| o.days.get_mut(i)) {
                let w = clock_to_work(h, m);
                if matches!(c.target, ClockTarget::OcrStart(_)) {
                    d.start = w;
                    if d.end <= d.start {
                        d.end = (d.start + 8 * 60).min(work_time::MAX);
                    }
                } else {
                    d.end = w.max(d.start + 5);
                }
                d.mode = EditMode::Work;
                d.keep = true;
            }
        }),
        ClockTarget::WeeklyPrompt => {
            with_mut(|a| a.repo.update_settings(|s| s.weekly_prompt_minutes = (h * 60 + m) as i32));
            app::commit();
        }
        ClockTarget::BreakStart => start_break(h, m),
        ClockTarget::ClockIn(d) | ClockTarget::ClockOut(d) => {
            let w = clock_to_work(h, m);
            let msg = with_mut(|a| {
                let Some(DayPlan::Work { start, end }) = a.repo.data.plan(d) else { return None };
                let (s, e, what) = if matches!(c.target, ClockTarget::ClockIn(_)) { (w, end, "in") } else { (start, w, "out") };
                if e <= s {
                    return Some(if what == "in" { "That's after your shift ends." } else { "That's before your shift starts." });
                }
                a.repo.set_plan(d, Some(DayPlan::Work { start: s, end: e }), sync::edit_time());
                None
            });
            match msg {
                Some(m) => with_mut(|a| a.ui.notice = Some(m.into())),
                None => app::commit_schedule(),
            }
        }
    }
}

// ---- breaks ----------------------------------------------------------------------------------

/// Starts a 30-minute break at the chosen clock time (today, or late last night).
fn start_break(h: u32, m: u32) {
    let now = local_now();
    let mut at = LocalTime(now.day().0 as i64 * 86_400 + (h * 3600 + m * 60) as i64);
    if at.0 > now.0 + 3600 {
        at = LocalTime(at.0 - 86_400); // e.g. picked 11:50 PM just after midnight
    }
    let start = local_to_ms(at);
    // Put in after the fact: the 30 minutes are already up, so you're most likely back at work.
    if start + BreakState::LENGTH_MS <= now_ms() {
        with_mut(|a| a.ui.notice = Some("That break is already over (30 minutes have passed), so you've probably clocked back in. No timer started.".into()));
        crate::dom::request_render();
        return;
    }
    with_mut(|a| a.repo.data.break_state = Some(BreakState { start, end: start + BreakState::LENGTH_MS, stage: 0 }));
    app::commit();
}

/// Records how far the break has gone (the colour never goes back after extending).
pub fn break_tick() {
    let changed = with_mut(|a| {
        let Some(b) = a.repo.data.break_state.as_mut() else { return false };
        let st = b.stage_at(now_ms());
        let changed = st != b.stage;
        b.stage = st;
        changed
    });
    if changed {
        app::commit();
    }
}

// ---- schedule photo import ------------------------------------------------------------------------

fn ocr(f: impl FnOnce(&mut OcrSheet)) {
    with_mut(|a| {
        if let Some(o) = a.ui.ocr.as_mut() {
            f(o);
        }
    });
}

/// Called from the photo picker's tap: asks for a photo (must start inside the tap), then reads it.
fn ocr_pick() {
    let (name, week) = with(|a| a.ui.ocr.as_ref().map(|o| (o.name.trim().to_string(), o.week)).unwrap_or_default());
    if name.is_empty() {
        ocr(|o| o.error = Some("Type your name as it's printed on the schedule first.".into()));
        return;
    }
    let promise = browser::glue("szPickImage", &[]);
    ocr(|o| {
        o.busy = true;
        o.error = None;
    });
    sync::update_prefs(|p| p.schedule_name = name.clone());
    spawn_local(async move {
        let image = match wasm_bindgen::JsCast::dyn_into::<js_sys::Promise>(promise) {
            Ok(p) => wasm_bindgen_futures::JsFuture::from(p).await.ok().and_then(|v| v.as_string()).unwrap_or_default(),
            Err(_) => String::new(),
        };
        if image.is_empty() {
            ocr(|o| o.busy = false);
            crate::dom::request_render();
            return;
        }
        let week = week.unwrap_or_else(|| local_now().day().week_start().plus(7));
        let body = json!({"image": image, "name": name, "week": week.iso()});
        let result = sync::call_any("/api/ocr", body).await;
        with_mut(|a| {
            let Some(o) = a.ui.ocr.as_mut() else { return };
            o.busy = false;
            match result {
                Ok(v) => {
                    let mut days: Vec<OcrDay> = Vec::new();
                    for (iso, d) in v["days"].as_object().into_iter().flatten() {
                        let Some(date) = Day::parse_iso(iso) else { continue };
                        let text = d["text"].as_str().unwrap_or("").to_string();
                        let (mode, start, end, keep) = match d["type"].as_str() {
                            Some("work") => (EditMode::Work, d["start"].as_i64().unwrap_or(960) as i32, d["end"].as_i64().unwrap_or(1440) as i32, true),
                            Some("off") => (EditMode::Off, 960, 1440, true),
                            _ => (EditMode::Unset, 960, 1440, false),
                        };
                        days.push(OcrDay { date, mode, start, end, text, keep });
                    }
                    days.sort_by_key(|d| d.date);
                    if days.is_empty() {
                        o.error = Some("Nothing was read. Try a sharper, straight-on photo.".into());
                    }
                    o.days = days;
                }
                Err(browser::FetchError::Http(_, body)) => {
                    o.error = Some(serde_json::from_str::<serde_json::Value>(&body).ok()
                        .and_then(|v| v["error"].as_str().map(str::to_string))
                        .unwrap_or_else(|| "The photo couldn't be read.".into()));
                }
                Err(_) => o.error = Some("You're offline. Reading a photo needs the server.".into()),
            }
        });
        crate::dom::request_render();
    });
}

fn ocr_save() {
    let Some(o) = with_mut(|a| a.ui.ocr.take()) else { return };
    with_mut(|a| {
        let t = sync::edit_time();
        for d in o.days.iter().filter(|d| d.keep) {
            let plan = match d.mode {
                EditMode::Work => Some(DayPlan::Work { start: d.start, end: d.end }),
                EditMode::Off => Some(DayPlan::Off),
                EditMode::Unset => None,
            };
            a.repo.set_plan(d.date, plan, t);
        }
    });
    app::commit_schedule();
}

// ---- debts -----------------------------------------------------------------------------------

fn debt(f: impl FnOnce(&mut DebtForm)) {
    with_mut(|a| {
        if let Some(d) = a.ui.debt.as_mut() {
            f(d);
            d.error = None;
        }
    });
}

fn debt_save() {
    let Some(f) = with(|a| a.ui.debt.clone()) else { return };
    if f.busy {
        return;
    }
    let amount = parse_rate(&f.amount).1;
    let err = if amount.is_none() {
        Some("Enter an amount, like 12.50.")
    } else if f.with.is_empty() && f.name.trim().is_empty() {
        Some("Who is it with?")
    } else {
        None
    };
    if let Some(e) = err {
        with_mut(|a| {
            if let Some(d) = a.ui.debt.as_mut() {
                d.error = Some(e.into());
            }
        });
        return;
    }
    debt(|d| d.busy = true);
    let body = json!({"with": f.with, "name": f.name.trim(), "dir": f.dir, "amount": amount, "note": f.note.trim()});
    spawn_local(async move {
        let r = sync::save_debt(body).await;
        with_mut(|a| match r {
            Ok(()) => a.ui.debt = None,
            Err(e) => {
                if let Some(d) = a.ui.debt.as_mut() {
                    d.busy = false;
                    d.error = Some(e);
                }
            }
        });
        crate::dom::request_render();
    });
}

// ---- accounts ------------------------------------------------------------------------------

pub fn new_account_form() -> AccountForm {
    // A random bright colour to start from.
    let hue = (js_sys::Math::random() * 360.0).floor();
    AccountForm { hue, sat: 85.0, acc_hue: hue, acc_sat: 85.0, acc_val: 100.0, ..Default::default() }
}

/// The setup screen on an empty server: its main account and the reset password.
pub fn setup_form() -> AccountForm {
    AccountForm { setup: true, reset_phrase: "IWantToDeleteAllData".into(), ..new_account_form() }
}

fn profile_form() -> Option<AccountForm> {
    let me = app::me()?;
    let (h, s, _) = hex_hsv(&me.color());
    let (ah, as_, av) = hex_hsv(&me.accent());
    Some(AccountForm {
        editing: true, name: me.real_name(), hue: h, sat: s,
        accent_custom: me.accent() != me.color(), acc_hue: ah, acc_sat: as_, acc_val: av, ..Default::default()
    })
}

fn account(f: impl FnOnce(&mut AccountForm)) {
    with_mut(|a| {
        if let Some(x) = a.ui.account.as_mut() {
            f(x);
        }
    });
}

fn save_account() {
    let Some(f) = with(|a| a.ui.account.clone()) else { return };
    if f.busy {
        return;
    }
    let name = f.name.trim().to_string();
    let err = if name.is_empty() {
        Some("Pick a name.")
    } else if !f.editing && f.password.chars().count() < 4 {
        Some("Use at least 4 characters for the password.")
    } else if !f.editing && f.password != f.password2 {
        Some("Passwords don't match.")
    } else if f.setup && f.reset_phrase.trim().is_empty() {
        Some("Pick a reset password (it can stay IWantToDeleteAllData).")
    } else {
        None
    };
    if let Some(e) = err {
        account(|x| x.error = Some(e.into()));
        return;
    }
    account(|x| {
        x.busy = true;
        x.error = None;
    });
    spawn_local(async move {
        let r = if f.editing {
            sync::update_profile(json!({"name": name, "color": f.color(), "accent": f.accent()})).await
        } else {
            sync::create_account(name, f.color(), f.accent(), f.password.clone(), f.setup.then(|| f.reset_phrase.trim().to_string())).await
        };
        with_mut(|a| match r {
            Ok(()) => a.ui.account = None,
            Err(e) => {
                if let Some(x) = a.ui.account.as_mut() {
                    x.busy = false;
                    x.error = Some(e);
                }
            }
        });
        crate::dom::request_render();
    });
}

// ---- theme ---------------------------------------------------------------------------------

fn set_theme_part(part: usize, value: &str) {
    let current = with(|a| crate::themes::parse(&a.repo.data.prefs.theme, a.repo.data.settings.dark_mode).spec());
    let mut parts: Vec<String> = current.split(':').map(str::to_string).collect();
    if parts.len() == 3 {
        parts[part] = value.to_string();
    }
    let spec = parts.join(":");
    sync::update_prefs(|p| p.theme = spec);
}

// ---- taps ----------------------------------------------------------------------------------

/// Returns false if the action isn't one of these.
pub fn click(act: &str, arg: &str) -> bool {
    let n = |s: &str| s.parse::<u32>().ok();
    match act {
        // clock panel
        "clk-h" => {
            if let Some(h) = n(arg) {
                clock(|c| {
                    c.hour = h;
                    if c.work_range && !work_ok(h, c.minute) {
                        c.minute = 0;
                    }
                    c.minutes_phase = true;
                });
            }
        }
        // A wheel hour: just the hour (the wheels have no minutes phase).
        "clk-wh" => {
            if let Some(h) = n(arg) {
                clock(|c| {
                    c.hour = h;
                    if c.work_range && !work_ok(h, c.minute) {
                        c.minute = 0;
                    }
                });
            }
        }
        "clk-m" => {
            if let Some(m) = n(arg) {
                clock(|c| c.minute = m);
            }
        }
        "clk-ampm" => clock(|c| {
            let pm = arg == "pm";
            let h = c.hour % 12 + if pm { 12 } else { 0 };
            if !c.work_range || work_ok(h, c.minute) {
                c.hour = h;
            }
        }),
        "clk-phase" => clock(|c| c.minutes_phase = arg == "m"),
        "clk-style" => sync::update_prefs(|p| p.clock_style = if arg == "ios" { "ios".into() } else { "android".into() }),
        "clk-ok" => finish_clock(),
        "clk-cancel" => with_mut(|a| a.ui.clock = None),

        // breaks
        "break-start" => open_clock(ClockTarget::BreakStart),
        "break-extend" => {
            with_mut(|a| {
                if let Some(b) = a.repo.data.break_state.as_mut() {
                    b.end += 60_000;
                }
            });
            app::commit();
        }
        "break-end" => {
            with_mut(|a| a.repo.data.break_state = None);
            app::commit();
        }

        // accounts
        "acct-new" => with_mut(|a| a.ui.account = Some(new_account_form())),
        "acct-edit" => {
            let f = profile_form();
            with_mut(|a| a.ui.account = f);
        }
        "acct-cancel" => with_mut(|a| a.ui.account = None),
        "acct-tab" => account(|x| x.tab = if arg == "1" { 1 } else { 0 }),
        "acct-accent-same" => account(|x| x.accent_custom = !x.accent_custom),
        "acct-swatch" => {
            let mut it = arg.split(':').filter_map(|v| v.parse::<f64>().ok());
            if let (Some(h), Some(s)) = (it.next(), it.next()) {
                account(|x| {
                    x.hue = h;
                    x.sat = s;
                });
            }
        }
        "acct-acc-swatch" => {
            let mut it = arg.split(':').filter_map(|v| v.parse::<f64>().ok());
            if let (Some(h), Some(s), Some(v)) = (it.next(), it.next(), it.next()) {
                account(|x| {
                    x.acc_hue = h;
                    x.acc_sat = s;
                    x.acc_val = v;
                    x.accent_custom = true;
                });
            }
        }
        "acct-save" => save_account(),

        // theme
        "theme-tab" => {
            let id = crate::themes::BASES.iter().find(|b| b.id == arg).map(|b| b.id);
            with_mut(|a| a.ui.theme_tab = id);
        }
        "theme-accent" => {
            // Picking an accent also picks the base tab that's open.
            let tab = with(|a| a.ui.theme_tab);
            if let Some(b) = tab {
                set_theme_part(0, b);
            }
            set_theme_part(1, arg);
        }
        "theme-style" => set_theme_part(2, arg),

        // photo import
        "ocr-open" => {
            let week = arg.parse::<i32>().ok().map(Day);
            let name = with(|a| a.repo.data.prefs.schedule_name.clone());
            with_mut(|a| a.ui.ocr = Some(OcrSheet { week, name, ..Default::default() }));
        }
        "ocr-pick" => ocr_pick(),
        "ocr-cancel" => with_mut(|a| a.ui.ocr = None),
        "ocr-mode" => {
            let mut it = arg.split(':').filter_map(|v| v.parse::<usize>().ok());
            if let (Some(i), Some(m)) = (it.next(), it.next()) {
                ocr(|o| {
                    if let Some(d) = o.days.get_mut(i) {
                        d.mode = match m {
                            1 => EditMode::Off,
                            2 => EditMode::Unset,
                            _ => EditMode::Work,
                        };
                        d.keep = true;
                    }
                });
            }
        }
        "ocr-keep" => {
            if let Ok(i) = arg.parse::<usize>() {
                ocr(|o| {
                    if let Some(d) = o.days.get_mut(i) {
                        d.keep = !d.keep;
                    }
                });
            }
        }
        "ocr-start" => {
            if let Ok(i) = arg.parse::<usize>() {
                open_clock(ClockTarget::OcrStart(i));
            }
        }
        "ocr-end" => {
            if let Ok(i) = arg.parse::<usize>() {
                open_clock(ClockTarget::OcrEnd(i));
            }
        }
        "ocr-save" => ocr_save(),
        // ---- clocking in / out early (tap Start or End on today's card) ----
        "clock-in" => {
            if let Ok(d) = arg.parse::<i32>() {
                open_clock(ClockTarget::ClockIn(Day(d)));
            }
        }
        "clock-out" => {
            if let Ok(d) = arg.parse::<i32>() {
                open_clock(ClockTarget::ClockOut(Day(d)));
            }
        }
        "notice-close" => with_mut(|a| a.ui.notice = None),
        // ---- change of plans (today's card) ----
        "plans" => {
            if let Ok(d) = arg.parse::<i32>() {
                with_mut(|a| a.ui.plans = Some(Day(d)));
            }
        }
        "plans-close" => with_mut(|a| a.ui.plans = None),
        "plans-off" => {
            let Some(d) = with_mut(|a| a.ui.plans.take()) else { return true };
            with_mut(|a| {
                if let Some(p @ DayPlan::Work { .. }) = a.repo.data.plan(d) {
                    a.ui.plans_undo = Some((d, p));
                }
                a.repo.set_plan(d, Some(DayPlan::Off), sync::edit_time());
                a.ui.notice = Some(if arg == "sick" {
                    "Feel better! Today is now a day off, so it's left out of your hours and pay.".into()
                } else {
                    "Today is now a day off, so it's left out of your hours and pay.".into()
                });
            });
            app::commit_schedule();
        }
        "plans-undo" => {
            let Some((d, p)) = with_mut(|a| a.ui.plans_undo.take()) else { return true };
            with_mut(|a| {
                a.ui.plans = None;
                a.ui.notice = None;
                a.repo.set_plan(d, Some(p), sync::edit_time());
            });
            app::commit_schedule();
        }
        "plans-in" | "plans-out" => {
            if let Some(d) = with_mut(|a| a.ui.plans.take()) {
                open_clock(if act == "plans-in" { ClockTarget::ClockIn(d) } else { ClockTarget::ClockOut(d) });
            }
        }
        "plans-edit" => {
            if let Some(d) = with_mut(|a| a.ui.plans.take()) {
                app::open_editor(d);
                // Going in on a day off: start on working hours.
                with_mut(|a| {
                    if let Some(ed) = a.ui.editor.as_mut() {
                        ed.mode = EditMode::Work;
                    }
                });
            }
        }
        // ---- inbox ----
        "inbox-dismiss" => {
            let id = arg.to_string();
            spawn_local(sync::dismiss_messages(vec![id]));
        }
        // ---- reset all data (the main account only) ----
        "reset-show" => {
            with_mut(|a| a.ui.reset_error = None);
            spawn_local(async {
                let r = sync::reset_phrase().await;
                with_mut(|a| match r {
                    Ok(p) => a.ui.show_phrase = Some(p),
                    Err(e) => a.ui.reset_error = Some(e),
                });
                crate::dom::request_render();
            });
        }
        "phrase-close" => with_mut(|a| a.ui.show_phrase = None),
        "reset-go" => {
            let phrase = with(|a| a.ui.reset_text.clone());
            if phrase.is_empty() {
                with_mut(|a| a.ui.reset_error = Some("Type the reset password first.".into()));
                return true;
            }
            with_mut(|a| {
                a.ui.reset_busy = true;
                a.ui.reset_error = None;
            });
            spawn_local(async move {
                let r = sync::reset_all(phrase).await;
                with_mut(|a| {
                    a.ui.reset_busy = false;
                    if let Err(e) = r {
                        a.ui.reset_error = Some(e);
                    }
                });
                crate::dom::request_render();
            });
        }
        // ---- pay: week summary and debts ----
        "pay-week" => {
            if let Ok(n) = arg.parse::<i32>() {
                with_mut(|a| a.ui.pay_week = n.clamp(-8, 8));
            }
        }
        "debt-new" => with_mut(|a| {
            let first = a.repo.data.other_people().first().map(|p| p.id()).unwrap_or_default();
            a.ui.debt = Some(DebtForm { with: first, dir: "owed".into(), ..Default::default() });
        }),
        "debt-cancel" => with_mut(|a| a.ui.debt = None),
        "debt-dir" => debt(|d| d.dir = if arg == "owe" { "owe".into() } else { "owed".into() }),
        "debt-save" => debt_save(),
        "debt-paid" | "debt-unpaid" => {
            let body = json!({"id": arg, "paid": if act == "debt-paid" { now_ms() } else { 0 }});
            spawn_local(async move {
                if let Err(e) = sync::save_debt(body).await {
                    with_mut(|a| a.ui.notice = Some(e));
                    crate::dom::request_render();
                }
            });
        }
        "debt-del" => {
            let body = json!({"id": arg, "deleted": now_ms()});
            spawn_local(async move {
                if let Err(e) = sync::save_debt(body).await {
                    with_mut(|a| a.ui.notice = Some(e));
                    crate::dom::request_render();
                }
            });
        }
        "ocr-retry" => ocr(|o| {
            o.days.clear();
            o.error = None;
        }),
        _ => return false,
    }
    true
}

/// Text and slider input for these features. Returns None if it isn't one of them.
pub fn input(name: &str, value: &str) -> Option<bool> {
    let f = || value.parse::<f64>().ok();
    match name {
        "acct-name" => account(|x| x.name = value.chars().take(24).collect()),
        "acct-reset" => account(|x| x.reset_phrase = value.chars().take(80).collect()),
        "reset-text" => with_mut(|a| {
            a.ui.reset_text = value.to_string();
            a.ui.reset_error = None;
        }),
        "debt-amount" => debt(|d| d.amount = value.chars().take(10).collect()),
        "debt-name" => debt(|d| d.name = value.chars().take(40).collect()),
        "debt-note" => debt(|d| d.note = value.chars().take(140).collect()),
        "acct-pw" => account(|x| x.password = value.to_string()),
        "acct-pw2" => account(|x| x.password2 = value.to_string()),
        "acct-hue" => account(|x| x.hue = f().unwrap_or(x.hue)),
        "acct-sat" => account(|x| x.sat = f().unwrap_or(x.sat)),
        "acct-acc-hue" => account(|x| {
            x.acc_hue = f().unwrap_or(x.acc_hue);
            x.accent_custom = true;
        }),
        "acct-acc-sat" => account(|x| {
            x.acc_sat = f().unwrap_or(x.acc_sat);
            x.accent_custom = true;
        }),
        "acct-acc-val" => account(|x| {
            x.acc_val = f().unwrap_or(x.acc_val);
            x.accent_custom = true;
        }),
        "ocr-name" => ocr(|o| o.name = value.chars().take(40).collect()),
        _ => return None,
    }
    Some(true)
}

/// Fields saved when you leave them (not on every key).
pub fn change(name: &str, value: &str) -> bool {
    if name == "debt-with" {
        debt(|d| d.with = value.to_string());
        crate::dom::request_render();
        return true;
    }
    if let Some(id) = name.strip_prefix("nick:") {
        let (id, nick) = (id.to_string(), value.split_whitespace().collect::<Vec<_>>().join(" "));
        let nick: String = nick.chars().take(24).collect();
        sync::update_prefs(move |p| {
            if nick.is_empty() {
                p.nicknames.remove(&id);
            } else {
                p.nicknames.insert(id, nick);
            }
        });
        return true;
    }
    false
}

/// Pay rate from the Pay tab: "18.50" or "18,50" both work.
pub fn parse_rate(text: &str) -> (String, Option<f64>) {
    let clean: String = text.chars().filter(|c| c.is_ascii_digit() || *c == '.' || *c == ',').take(9).collect();
    let rate = clean.replace(',', ".").parse::<f64>().ok().filter(|v| *v > 0.0 && *v < 10_000.0);
    (clean, rate)
}

/// "15", "12,5" -> a tax percentage (0 to 70). Empty means "use the default".
pub fn parse_tax(text: &str) -> Option<f64> {
    text.trim().replace(',', ".").trim_end_matches('%').parse::<f64>().ok().filter(|v| (0.0..=70.0).contains(v)).map(|v| (v * 10.0).round() / 10.0)
}

/// The person a carpool-limit message should be about (open count etc.).
pub fn open_carpool_limit_reached() -> bool {
    with(|a| a.repo.data.my_open_carpools(local_now().day()).len() >= 3)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn colours_round_trip_and_stay_bright() {
        assert_eq!(hsv_hex(0.0, 100.0, 100.0), "#FF0000");
        assert_eq!(hsv_hex(180.0, 100.0, 100.0), "#00FFFF");
        assert_eq!(hsv_hex(0.0, 0.0, 100.0), "#FFFFFF");
        assert_eq!(hsv_hex(0.0, 0.0, 0.0), "#000000");
        for h in (0..360).step_by(7) {
            for s in [0.0, 30.0, 100.0] {
                let c = hsv_hex(h as f64, s, 100.0);
                let max = (1..6).step_by(2).map(|i| u8::from_str_radix(&c[i..i + 2], 16).unwrap()).max().unwrap();
                assert_eq!(max, 255, "{c} must have a channel at 255");
            }
        }
        let (h, s, v) = hex_hsv("#00FFFF");
        assert_eq!((h.round(), s.round(), v.round()), (180.0, 100.0, 100.0));
    }

    #[test]
    fn clock_and_work_minutes() {
        assert_eq!(work_to_clock(960), (16, 0));
        assert_eq!(work_to_clock(1530), (1, 30));
        assert_eq!(clock_to_work(1, 30), 1530);
        assert_eq!(clock_to_work(23, 45), 1425);
        assert!(work_ok(12, 0) && work_ok(2, 0) && work_ok(0, 30));
        assert!(work_ok(5, 0) && work_ok(9, 0) && work_ok(11, 55));
        assert!(!work_ok(2, 5) && !work_ok(4, 59));
        assert_eq!(clock_to_work(6, 0), 360);
    }

    #[test]
    fn rate_accepts_comma_or_dot() {
        assert_eq!(parse_rate("18,50").1, Some(18.5));
        assert_eq!(parse_rate("18.50").1, Some(18.5));
        assert_eq!(parse_rate("$ 20").1, Some(20.0));
        assert_eq!(parse_rate("").1, None);
        assert_eq!(parse_rate("abc").0, "");
    }
}
