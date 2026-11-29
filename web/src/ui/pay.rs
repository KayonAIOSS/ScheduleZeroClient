//! The Pay tab: hourly rate, hours worked recently and pay estimates. Hours come from the shifts
//! entered; "worked" counts only time that has already passed.

use super::*;
use crate::app::App;
use crate::model::AppData;
use crate::time::{fmt, Day, LocalTime};
use std::fmt::Write;

fn money(rate: Option<f64>, minutes: i64) -> String {
    rate.map(|r| fmt::money(r * minutes as f64 / 60.0)).unwrap_or_else(|| "—".into())
}

fn hours(minutes: i64) -> String {
    fmt::hours(minutes as i32)
}

fn after_tax(data: &AppData, minutes: i64) -> String {
    data.prefs.hourly_rate.map(|r| fmt::money(data.prefs.after_tax(r * minutes as f64 / 60.0))).unwrap_or_else(|| "—".into())
}

fn tax_label(data: &AppData) -> String {
    let t = data.prefs.tax();
    if t.fract() == 0.0 { format!("after {t:.0}% tax") } else { format!("after {t:.1}% tax") }
}

/// One week at a time (arrows): hours, gross pay, and a simple after-tax estimate (a flat
/// percentage you can set; real withholding depends on things the app doesn't know).
fn week_card(a: &App, this_week: Day) -> String {
    let data = &a.repo.data;
    let off = a.ui.pay_week;
    let w = this_week.plus(7 * off);
    let minutes = data.week_minutes(w) as i64;
    let rel = match off {
        0 => "This week".to_string(),
        1 => "Next week".into(),
        -1 => "Last week".into(),
        n if n > 1 => format!("In {n} weeks"),
        n => format!("{} weeks ago", -n),
    };
    let gross = data.prefs.hourly_rate.map(|r| fmt::money(r * minutes as f64 / 60.0)).unwrap_or_else(|| "Add your rate".into());
    format!(
        r#"<div class="card pad16"><div class="row center">{}<div class="grow center-text"><div class="t-title-l">{rel}</div><div class="t-body dim">{}</div></div>{}</div>
<div class="pay-grid three mt12"><div class="center-text"><div class="pay-big">{}</div><div class="t-small dim">hours</div></div><div class="center-text"><div class="pay-big">{gross}</div><div class="t-small dim">gross pay</div></div><div class="center-text"><div class="pay-big">{}</div><div class="t-small dim">{}</div></div></div>{}</div>"#,
        icon_btn("left", "Previous week", "pay-week", &(off - 1).to_string(), off <= -8),
        fmt::week_range(w),
        icon_btn("right", "Next week", "pay-week", &(off + 1).to_string(), off >= 8),
        hours(minutes),
        after_tax(data, minutes),
        tax_label(data),
        if off != 0 { format!(r#"<button class="btn text full mt8" data-act="pay-week" data-arg="0">Back to this week</button>"#) } else { String::new() }
    )
}

/// Who owes whom. People with accounts see the same debt and either can mark it paid.
fn debts(a: &App) -> String {
    let data = &a.repo.data;
    let Some(me) = data.me else { return String::new() };
    let me = me.id();
    let name_of = |d: &crate::model::Debt| -> String {
        match d.other(&me) {
            (Some(id), _) => crate::model::Person::from_id(&id).map(|p| p.name()).unwrap_or_else(|| "Someone".into()),
            (None, n) => n,
        }
    };
    // Totals per person (unpaid only): positive = they owe me.
    let mut totals: Vec<(String, f64)> = vec![];
    for d in data.debts.iter().filter(|d| d.paid == 0) {
        let n = name_of(d);
        let v = if d.i_owe(&me) { -d.amount } else { d.amount };
        match totals.iter_mut().find(|(k, _)| *k == n) {
            Some((_, t)) => *t += v,
            None => totals.push((n, v)),
        }
    }
    let mut out = String::new();
    if !totals.is_empty() {
        let mut rows = String::new();
        for (n, t) in &totals {
            if t.abs() < 0.005 {
                continue;
            }
            let (txt, cls) = if *t > 0.0 { (format!("owes you {}", fmt::money(*t)), "accent") } else { (format!("you owe {}", fmt::money(-t)), "error") };
            let _ = write!(rows, r#"<div class="list-row tight"><span class="t-title grow">{}</span><span class="t-title {cls}">{txt}</span></div>"#, esc(n));
        }
        if !rows.is_empty() {
            let _ = write!(out, r#"<div class="card list">{rows}</div>"#);
        }
    }
    let mut list = String::new();
    for d in &data.debts {
        let n = name_of(d);
        let what = if d.i_owe(&me) { format!("You owe {}", esc(&n)) } else { format!("{} owes you", esc(&n)) };
        let paid = d.paid != 0;
        let mut actions = if paid { btn("text", "Not paid", "debt-unpaid", &d.id) } else { btn("tonal", "Paid", "debt-paid", &d.id) };
        if d.by == me {
            actions.push_str(&btn("text", "Delete", "debt-del", &d.id));
        }
        let _ = write!(
            list,
            r#"<div class="list-row{}"><div class="grow"><div class="t-title">{what} · {}</div><div class="t-small dim">{}{}</div></div><div class="row gap4">{actions}</div></div><div class="divider"></div>"#,
            if paid { " done" } else { "" },
            fmt::money(d.amount),
            if paid { "Paid" } else { "Not paid yet" },
            if d.note.is_empty() { String::new() } else { format!(" · {}", esc(&d.note)) }
        );
    }
    if !list.is_empty() {
        let _ = write!(out, r#"<div class="card list">{}</div>"#, list.trim_end_matches(r#"<div class="divider"></div>"#));
    }
    match &a.ui.debt {
        None => {
            if data.debts.is_empty() {
                out.push_str(r#"<div class="card pad16 t-body dim">Keep track of money between you and others: gas money, lunch, a loan.</div>"#);
            }
            out.push_str(&btn("tonal", "Add a debt", "debt-new", ""));
        }
        Some(f) => {
            let mut opts = String::new();
            for p in data.other_people() {
                let id = p.id();
                let _ = write!(opts, r#"<option value="{}"{}>{}</option>"#, esc(&id), if f.with == id { " selected" } else { "" }, esc(&p.name()));
            }
            let _ = write!(opts, r#"<option value=""{}>Someone else…</option>"#, if f.with.is_empty() { " selected" } else { "" });
            let name = if f.with.is_empty() {
                format!(
                    r#"<label class="field mt10"><span class="field-label">Name (only you see this one)</span><span class="field-box"><input type="text" maxlength="40" autocomplete="off" data-input="debt-name" value="{}"></span></label>"#,
                    esc(&f.name)
                )
            } else {
                String::new()
            };
            let seg = |v: &str, l: &str| format!(r#"<button class="seg{}" data-act="debt-dir" data-arg="{v}">{l}</button>"#, if f.dir == v { " on" } else { "" });
            let err = f.error.as_ref().map(|e| format!(r#"<div class="t-small error mt8">{}</div>"#, esc(e))).unwrap_or_default();
            let _ = write!(
                out,
                r#"<div class="card list"><div class="list-col"><div class="t-title">New debt</div>
<label class="field mt10"><span class="field-label">With</span><span class="field-box"><select data-change="debt-with">{opts}</select></span></label>{name}
<div class="segmented mt10">{}{}</div>
<label class="field mt10"><span class="field-label">Amount</span><span class="field-box"><span class="dim">$</span><input type="text" inputmode="decimal" autocomplete="off" data-input="debt-amount" value="{}" placeholder="0.00"></span></label>
<label class="field mt10"><span class="field-label">Note (optional)</span><span class="field-box"><input type="text" maxlength="140" autocomplete="off" data-input="debt-note" value="{}" placeholder="e.g. gas Friday"></span></label>{err}
<div class="row mt12 gap8"><span class="grow"></span>{}{}</div></div></div>"#,
                seg("owed", "They owe me"),
                seg("owe", "I owe them"),
                esc(&f.amount),
                esc(&f.note),
                btn("text", "Cancel", "debt-cancel", ""),
                btn_disabled("filled", if f.busy { "Saving…" } else { "Add" }, "debt-save", "", f.busy)
            );
        }
    }
    out
}

pub fn screen(a: &App, now: LocalTime) -> String {
    let data: &AppData = &a.repo.data;
    let rate = data.prefs.hourly_rate;
    let this_week = data.active_work_date(now).week_start();
    let week_start = this_week.at(0);
    let week_end = this_week.plus(7).at(0);
    let worked_now = data.minutes_worked(week_start, now);
    let scheduled = data.minutes_worked(week_start, week_end);

    let rate_card = format!(
        r#"<div class="card list"><div class="list-col"><label class="field"><span class="field-label">Hourly pay</span><span class="field-box"><span class="dim">$</span><input type="text" inputmode="decimal" autocomplete="off" id="rate" data-input="rate" value="{}" placeholder="0.00"></span></label><div class="t-small dim">A comma works too (18,50). Saved to your account.</div></div><div class="divider"></div><div class="list-col"><label class="field"><span class="field-label">Tax, roughly</span><span class="field-box"><input type="text" inputmode="decimal" autocomplete="off" id="tax" data-input="tax" value="{}" placeholder="{:.0}"><span class="dim">%</span></span></label><div class="t-small dim">For the after-tax estimate. Your pay stub shows the real share (taxes ÷ gross). Leave empty for about {:.0}%.</div></div></div>"#,
        esc(&a.ui.rate_text),
        data.prefs.tax_rate.map(|t| if t.fract() == 0.0 { format!("{t:.0}") } else { format!("{t:.1}") }).unwrap_or_default(),
        crate::model::DEFAULT_TAX,
        crate::model::DEFAULT_TAX
    );
    let now_card = format!(
        r#"<div class="card pay-now"><div class="t-label accent">THIS WEEK · {}</div>
<div class="pay-grid mt12"><div><div class="t-label dim">WORKED SO FAR</div><div class="pay-big">{}</div><div class="t-body dim">{}</div><div class="t-small dim">{} {}</div></div>
<div><div class="t-label dim">SCHEDULED</div><div class="pay-big">{}</div><div class="t-body dim">{}</div><div class="t-small dim">{} {}</div></div></div></div>"#,
        fmt::week_range(this_week),
        hours(worked_now),
        money(rate, worked_now),
        after_tax(data, worked_now),
        tax_label(data),
        hours(scheduled),
        money(rate, scheduled),
        after_tax(data, scheduled),
        tax_label(data)
    );

    // Recent weeks: up to 8 before this one (as far back as this device keeps schedules).
    let mut rows = String::new();
    let (mut total4, mut weeks4) = (0i64, 0);
    for i in 1..=8 {
        let w: Day = this_week.plus(-7 * i);
        let m = data.minutes_worked(w.at(0), w.plus(7).at(0));
        if m == 0 && !data.has_any_entry(w) {
            continue;
        }
        if i <= 4 {
            total4 += m;
            weeks4 += 1;
        }
        let _ = write!(
            rows,
            r#"<div class="list-row tight"><div class="grow"><div class="t-title">{}</div><div class="t-small dim">{} shifts</div></div><div class="right"><div class="t-title">{}</div><div class="t-small dim">{}</div></div></div><div class="divider"></div>"#,
            fmt::week_range(w),
            data.week_shift_count(w),
            hours(m),
            money(rate, m)
        );
    }
    let history = if rows.is_empty() {
        r#"<div class="card pad16 t-body dim">No earlier weeks on this device yet. They fill in as weeks go by.</div>"#.to_string()
    } else {
        format!(r#"<div class="card list">{}</div>"#, rows.trim_end_matches(r#"<div class="divider"></div>"#))
    };
    let summary = if weeks4 > 0 {
        format!(
            r#"<div class="card pad16"><div class="row"><div class="grow"><div class="t-label dim">LAST {} WEEKS</div><div class="t-title-l">{}</div><div class="t-body dim">{}</div></div><div class="right"><div class="t-label dim">PER WEEK</div><div class="t-title-l">{}</div><div class="t-body dim">{}</div></div></div></div>"#,
            weeks4,
            hours(total4),
            money(rate, total4),
            hours(total4 / weeks4 as i64),
            money(rate, total4 / weeks4 as i64)
        )
    } else {
        String::new()
    };
    let next = this_week.plus(7);
    let next_min = data.minutes_worked(next.at(0), next.plus(7).at(0));
    let next_card = if next_min > 0 {
        format!(
            r#"<div class="card pad16 row center"><div class="grow"><div class="t-label dim">NEXT WEEK (SCHEDULED)</div><div class="t-body dim">{}</div></div><div class="right"><div class="t-title">{}</div><div class="t-small dim">{}</div></div></div>"#,
            fmt::week_range(next),
            hours(next_min),
            money(rate, next_min)
        )
    } else {
        String::new()
    };
    let body = format!(
        "{}{now_card}{summary}{next_card}{}{history}{}{rate_card}{}{}",
        week_card(a, this_week),
        section("Recent weeks"),
        section("Rate"),
        section("Debts"),
        debts(a)
    );
    if a.ui.desktop {
        return format!(r#"<div class="d-head"><div class="t-headline">Pay</div></div><div class="pay-col">{body}</div>"#);
    }
    format!(r#"{}<div class="content">{body}</div>"#, top_bar(r#"<span class="t-title-l">Pay</span>"#, false, ""))
}
