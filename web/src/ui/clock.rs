//! The clock panel, used for every time in the app. Two faces, made from scratch, same time:
//! - Android: a round dial; pick the hour, then the minutes.
//! - iOS: scrolling wheels for hour and minutes (and AM/PM).
//! The switch at the bottom picks the face; the choice is saved to the account.

use super::*;
use crate::app::{App, ClockPicker, ClockTarget};
use crate::features::work_ok;
use std::fmt::Write;

fn title(t: ClockTarget) -> &'static str {
    match t {
        ClockTarget::EditorStart | ClockTarget::OcrStart(_) => "Start time",
        ClockTarget::EditorEnd | ClockTarget::OcrEnd(_) => "End time",
        ClockTarget::WeeklyPrompt => "Sunday reminder at",
        ClockTarget::BreakStart => "Break started at",
        ClockTarget::ClockIn(_) => "Clocked in at (early or late)",
        ClockTarget::ClockOut(_) => "Clocked out at (early or late)",
    }
}

fn h12(h: u32) -> u32 {
    if h % 12 == 0 { 12 } else { h % 12 }
}

/// Position on a circle: (left %, top %) for item `i` of `n`, starting at 12 o'clock.
fn on_circle(i: u32, n: u32, radius: f64) -> (f64, f64) {
    let a = (i as f64 / n as f64) * std::f64::consts::TAU - std::f64::consts::FRAC_PI_2;
    (50.0 + radius * a.cos(), 50.0 + radius * a.sin())
}

fn dial(c: &ClockPicker, use24: bool) -> String {
    // The numbers sit in their own box keyed by phase, so switching hours -> minutes fades them
    // like Android's dial. Taps hit the numbers; drags are handled in dom.rs (`.dial` pointer events).
    let mut nums = format!(r#"<div class="dial-nums" data-key="dn-{}">"#, if c.minutes_phase { "m" } else { "h" });
    let mut inner_sel = false;
    if !c.minutes_phase {
        let rings: Vec<(Vec<u32>, f64)> = if use24 {
            vec![((0..12).map(|i| if i == 0 { 12 } else { i }).collect(), 40.0), ((0..12).map(|i| if i == 0 { 0 } else { i + 12 }).collect(), 26.0)]
        } else {
            let pm = c.hour >= 12;
            vec![((0..12).map(|i| (if i == 0 { 0 } else { i }) + if pm { 12 } else { 0 }).collect(), 40.0)]
        };
        for (hours, r) in rings.iter() {
            for (i, h) in hours.iter().enumerate() {
                let (x, y) = on_circle(i as u32, 12, *r);
                let on = *h == c.hour;
                if on && *r < 30.0 {
                    inner_sel = true;
                }
                let ok = !c.work_range || work_ok(*h, 0);
                let label = if use24 { format!("{h:02}") } else { h12(*h).to_string() };
                let _ = write!(
                    nums,
                    r#"<button class="dial-num{}{}" style="left:{x:.2}%;top:{y:.2}%" data-act="clk-h" data-arg="{h}"{}>{label}</button>"#,
                    if on { " on" } else { "" },
                    if *r < 30.0 { " inner" } else { "" },
                    if ok { "" } else { " disabled" }
                );
            }
        }
    } else {
        for i in 0..12u32 {
            let m = i * 5;
            let (x, y) = on_circle(i, 12, 40.0);
            let ok = !c.work_range || work_ok(c.hour, m);
            let _ = write!(
                nums,
                r#"<button class="dial-num{}" style="left:{x:.2}%;top:{y:.2}%" data-act="clk-m" data-arg="{m}"{}>{m:02}</button>"#,
                if m == c.minute { " on" } else { "" },
                if ok { "" } else { " disabled" }
            );
        }
    }
    nums.push_str("</div>");
    // The hand turns (CSS transition) instead of jumping; a dot marks minutes between the fives.
    let dot = c.minutes_phase && c.minute % 5 != 0;
    format!(
        r#"<div class="dial" data-dial="1"><div class="dial-hand{}" style="transform:rotate({:.1}deg)"><span class="dial-knob{}"></span></div><span class="dial-center"></span>{nums}</div>"#,
        if inner_sel { " inner" } else { "" },
        c.hand,
        if dot { " dot" } else { "" }
    )
}

/// How many copies of the hour and minute lists a wheel holds, so it seems to go round forever.
pub const WHEEL_COPIES: usize = 5;

fn wheel(items: &[(String, String, bool, bool)], act: &str, looped: bool) -> String {
    // items: (arg, label, selected, allowed). Scrolling picks whatever stops in the band (dom.rs).
    let copies = if looped { WHEEL_COPIES } else { 1 };
    let mut out = format!(
        r#"<div class="wheel" data-wheel="{act}" data-loop="{}"><div class="wheel-pad"></div>"#,
        if looped { items.len() } else { 0 }
    );
    for copy in 0..copies {
        let middle = copy == copies / 2;
        for (arg, label, on, ok) in items {
            let _ = write!(
                out,
                r#"<button class="wheel-item{}" data-act="{act}" data-arg="{arg}"{}{}>{label}</button>"#,
                if *on { " on" } else { "" },
                if *on && middle { " data-scroll-once" } else { "" },
                if *ok { "" } else { " disabled" }
            );
        }
    }
    out.push_str(r#"<div class="wheel-pad"></div></div>"#);
    out
}

fn wheels(c: &ClockPicker, use24: bool) -> String {
    let hours: Vec<(String, String, bool, bool)> = if use24 {
        (0..24).map(|h| (h.to_string(), format!("{h:02}"), h == c.hour, !c.work_range || work_ok(h, 0))).collect()
    } else {
        let pm = c.hour >= 12;
        (1..=12)
            .map(|v| {
                let h = (v % 12) + if pm { 12 } else { 0 };
                (h.to_string(), v.to_string(), h == c.hour, !c.work_range || work_ok(h, 0))
            })
            .collect()
    };
    // Every minute, like the iPhone.
    let minutes: Vec<(String, String, bool, bool)> =
        (0..60).map(|m| (m.to_string(), format!("{m:02}"), m == c.minute, !c.work_range || work_ok(c.hour, m))).collect();
    let mut out = String::from(r#"<div class="wheels"><div class="wheel-band"></div>"#);
    out.push_str(&wheel(&hours, "clk-wh", true));
    out.push_str(r#"<span class="wheel-colon">:</span>"#);
    out.push_str(&wheel(&minutes, "clk-m", true));
    if !use24 {
        let pm = c.hour >= 12;
        let am_ok = !c.work_range || work_ok(c.hour % 12, c.minute);
        let pm_ok = !c.work_range || work_ok(c.hour % 12 + 12, c.minute);
        out.push_str(&wheel(
            &[("am".into(), "AM".into(), !pm, am_ok), ("pm".into(), "PM".into(), pm, pm_ok)],
            "clk-ampm",
            false,
        ));
    }
    out.push_str("</div>");
    out
}

pub fn panel(c: &ClockPicker, a: &App) -> String {
    let use24 = a.repo.data.settings.use24h;
    let ios = a.repo.data.prefs.clock_style == "ios";
    let (hh, mm) = (if use24 { format!("{:02}", c.hour) } else { h12(c.hour).to_string() }, format!("{:02}", c.minute));
    let ampm = if use24 { String::new() } else {
        let pm = c.hour >= 12;
        format!(
            r#"<span class="ampm"><button class="{}" data-act="clk-ampm" data-arg="am">AM</button><button class="{}" data-act="clk-ampm" data-arg="pm">PM</button></span>"#,
            if pm { "" } else { "on" },
            if pm { "on" } else { "" }
        )
    };
    let readout = if ios {
        String::new()
    } else {
        format!(
            r#"<div class="readout"><button class="{}" data-act="clk-phase" data-arg="h">{hh}</button><span>:</span><button class="{}" data-act="clk-phase" data-arg="m">{mm}</button>{ampm}</div>"#,
            if c.minutes_phase { "" } else { "on" },
            if c.minutes_phase { "on" } else { "" }
        )
    };
    let face = if ios { wheels(c, use24) } else { dial(c, use24) };
    let hint = if c.work_range { r#"<div class="t-small dim center-text mt8">Shifts run between 5:00 AM and 2:00 AM.</div>"# } else { "" };
    let ok_label = match c.target {
        ClockTarget::BreakStart => "Start break",
        ClockTarget::ClockIn(_) => "Clock in",
        ClockTarget::ClockOut(_) => "Clock out",
        _ => "OK",
    };
    let note = match c.target {
        ClockTarget::BreakStart => r#"<div class="t-body dim center-text mt4">A 30-minute timer starts from this time. Move it if your break started earlier.</div>"#,
        ClockTarget::ClockIn(_) => r#"<div class="t-body dim center-text mt4">Starts at the time now. Today's start time changes to this.</div>"#,
        ClockTarget::ClockOut(_) => r#"<div class="t-body dim center-text mt4">Starts at the time now. Today's end time changes to this.</div>"#,
        _ => "",
    };
    format!(
        r#"<div class="overlay as-dialog" data-key="ov-clock"><div class="scrim" data-act="close-overlay"></div><div class="sheet clock-sheet" role="dialog" aria-modal="true">
<div class="t-headline-s center-text">{}</div>{note}{readout}<div class="clock-face{}">{face}</div>{hint}
<div class="clock-style mt16"><span class="t-label dim">ANDROID</span><button class="switch duo{}" role="switch" aria-checked="{ios}" aria-label="iOS style clock" data-act="clk-style" data-arg="{}"><span></span></button><span class="t-label dim">IOS</span></div>
<div class="row center mt12"><span class="grow"></span>{}{}</div></div></div>"#,
        title(c.target),
        if ios { " ios" } else { "" },
        if ios { " on" } else { "" },
        if ios { "android" } else { "ios" },
        btn("text", "Cancel", "clk-cancel", ""),
        btn("filled", ok_label, "clk-ok", "")
    )
}
