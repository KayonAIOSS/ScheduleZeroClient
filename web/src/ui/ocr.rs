//! Experimental: read a photo of the printed schedule. Type your name as printed, take or pick a
//! photo, then check each day before saving.

use super::*;
use crate::app::{App, EditMode, OcrSheet};
use crate::time::fmt;
use std::fmt::Write;

pub fn sheet(o: &OcrSheet, a: &App) -> String {
    let use24 = a.repo.data.settings.use24h;
    let kind = if a.ui.desktop { "as-modal" } else { "as-sheet" };
    let week = o.week.map(|w| format!(" · week of {}", fmt::month_day(w))).unwrap_or_default();
    let err = o.error.as_ref().map(|e| format!(r#"<div class="t-body error mt10">{}</div>"#, esc(e))).unwrap_or_default();
    let body = if o.days.is_empty() {
        format!(
            r#"<p class="t-body dim mt8">Take a photo of the paper schedule (straight on, sharp, the whole week visible). It finds your row and the dates, then you check everything before it's saved.</p>
<label class="field mt12"><span class="field-label">Your name as printed on the schedule</span><span class="field-box"><input type="text" id="ocr-name" maxlength="40" autocomplete="off" data-input="ocr-name" value="{}" placeholder="e.g. Smith, K"></span></label>{err}
<div class="row center gap8 mt20"><span class="grow"></span>{}{}</div>"#,
            esc(&o.name),
            btn("text", "Cancel", "ocr-cancel", ""),
            if o.busy {
                r#"<button class="btn filled" disabled><span class="spinner"></span>Reading…</button>"#.to_string()
            } else {
                format!(r#"<button class="btn filled" data-act="ocr-pick">{}<span>Take or pick photo</span></button>"#, icon("camera"))
            }
        )
    } else {
        let mut rows = String::new();
        for (i, d) in o.days.iter().enumerate() {
            let seg = |m: EditMode, n: usize, label: &str| {
                format!(r#"<button class="seg{}" data-act="ocr-mode" data-arg="{i}:{n}">{label}</button>"#, if d.mode == m { " on" } else { "" })
            };
            let times = if d.mode == EditMode::Work {
                format!(
                    r#"<div class="row gap8 mt6"><button class="chip" data-act="ocr-start" data-arg="{i}">{}</button><span class="dim">–</span><button class="chip" data-act="ocr-end" data-arg="{i}">{}</button></div>"#,
                    fmt::work_minutes(d.start, use24),
                    fmt::work_minutes(d.end, use24)
                )
            } else {
                String::new()
            };
            let _ = write!(
                rows,
                r#"<div class="ocr-row{}"><div class="row center gap8"><button class="check{}" role="checkbox" aria-checked="{}" data-act="ocr-keep" data-arg="{i}"></button><div class="grow"><div class="t-title">{}, {}</div><div class="t-small dim">Read: “{}”</div></div></div><div class="segmented small mt6">{}{}{}</div>{times}</div>"#,
                if d.keep { "" } else { " skipped" },
                if d.keep { " on" } else { "" },
                d.keep,
                fmt::day_name(d.date),
                fmt::month_day(d.date),
                esc(if d.text.is_empty() { "nothing" } else { d.text.as_str() }),
                seg(EditMode::Work, 0, "Work"),
                seg(EditMode::Off, 1, "Off"),
                seg(EditMode::Unset, 2, "Not set")
            );
        }
        format!(
            r#"<p class="t-body dim mt8">Check each day. Unticked days are left as they are.</p><div class="ocr-list mt12">{rows}</div>{err}
<div class="row center gap8 mt20">{}<span class="grow"></span>{}{}</div>"#,
            btn("text", "Try another photo", "ocr-retry", ""),
            btn("text", "Cancel", "ocr-cancel", ""),
            btn("filled", "Save week", "ocr-save", "")
        )
    };
    format!(
        r#"<div class="overlay {kind}" data-key="ov-ocr"><div class="scrim" data-act="close-overlay"></div><div class="sheet" role="dialog" aria-modal="true"><div class="grabber"></div><div class="row center gap8"><div class="t-headline-s grow">Scan schedule{}</div><span class="pill-tag">BETA</span></div>{body}</div></div>"#,
        esc(&week)
    )
}
