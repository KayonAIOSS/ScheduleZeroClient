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

pub fn screen(a: &App, now: LocalTime) -> String {
    let data: &AppData = &a.repo.data;
    let rate = data.prefs.hourly_rate;
    let this_week = data.active_work_date(now).week_start();
    let week_start = this_week.at(0);
    let week_end = this_week.plus(7).at(0);
    let worked_now = data.minutes_worked(week_start, now);
    let scheduled = data.minutes_worked(week_start, week_end);

    let rate_card = format!(
        r#"<div class="card list"><div class="list-col"><label class="field"><span class="field-label">Hourly pay</span><span class="field-box"><span class="dim">$</span><input type="text" inputmode="decimal" autocomplete="off" id="rate" data-input="rate" value="{}" placeholder="0.00"></span></label><div class="t-small dim">A comma works too (18,50). Saved to your account. Estimates are before tax.</div></div></div>"#,
        esc(&a.ui.rate_text)
    );
    let now_card = format!(
        r#"<div class="card pay-now"><div class="t-label accent">THIS WEEK · {}</div>
<div class="pay-grid mt12"><div><div class="t-label dim">WORKED SO FAR</div><div class="pay-big">{}</div><div class="t-body dim">{}</div></div>
<div><div class="t-label dim">SCHEDULED</div><div class="pay-big">{}</div><div class="t-body dim">{}</div></div></div></div>"#,
        fmt::week_range(this_week),
        hours(worked_now),
        money(rate, worked_now),
        hours(scheduled),
        money(rate, scheduled)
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
    let body = format!("{now_card}{summary}{next_card}{}{history}{}{rate_card}", section("Recent weeks"), section("Rate"));
    if a.ui.desktop {
        return format!(r#"<div class="d-head"><div class="t-headline">Pay</div></div><div class="pay-col">{body}</div>"#);
    }
    format!(r#"{}<div class="content">{body}</div>"#, top_bar(r#"<span class="t-title-l">Pay</span>"#, false, ""))
}
