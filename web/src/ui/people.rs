//! Creating an account / editing your profile (name, colour, accent, password), and the Settings
//! sections for your profile and nicknames for other people.

use super::*;
use crate::app::{AccountForm, App};
use crate::features::hsv_hex;
use crate::model::Person;
use std::fmt::Write;

const HUES: [u32; 12] = [0, 30, 50, 70, 100, 140, 180, 200, 220, 260, 285, 320];

fn color_tab(f: &AccountForm) -> String {
    let mut sw = String::new();
    for s in [100u32, 65, 35] {
        for h in HUES {
            let c = hsv_hex(h as f64, s as f64, 100.0);
            let on = (f.hue - h as f64).abs() < 0.5 && (f.sat - s as f64).abs() < 0.5;
            let _ = write!(sw, r#"<button class="swatch-btn{}" style="background:{c}" aria-label="{c}" data-act="acct-swatch" data-arg="{h}:{s}"></button>"#, if on { " on" } else { "" });
        }
    }
    let white_on = f.sat < 0.5;
    let _ = write!(sw, r#"<button class="swatch-btn{}" style="background:#FFFFFF" aria-label="White" data-act="acct-swatch" data-arg="0:0"></button>"#, if white_on { " on" } else { "" });
    format!(
        r#"<div class="swatches">{sw}</div>
<label class="field mt12"><span class="field-label">Hue</span><input type="range" class="slider hue" min="0" max="359" step="1" value="{:.0}" data-input="acct-hue"></label>
<label class="field"><span class="field-label">Strength (all the way left = white)</span><input type="range" class="slider" min="0" max="100" step="1" value="{:.0}" data-input="acct-sat"></label>
<div class="t-small dim">Your colour is always fully bright: {}</div>"#,
        f.hue,
        f.sat,
        f.color()
    )
}

fn accent_tab(f: &AccountForm) -> String {
    let mut sw = String::new();
    for (s, v) in [(100u32, 100u32), (100, 55)] {
        for h in HUES {
            let c = hsv_hex(h as f64, s as f64, v as f64);
            let _ = write!(sw, r#"<button class="swatch-btn" style="background:{c}" aria-label="{c}" data-act="acct-acc-swatch" data-arg="{h}:{s}:{v}"></button>"#);
        }
    }
    for (label, v) in [("White", 100u32), ("Light gray", 75), ("Gray", 45), ("Dark gray", 20), ("Black", 0)] {
        let c = hsv_hex(0.0, 0.0, v as f64);
        let _ = write!(sw, r#"<button class="swatch-btn" style="background:{c}" aria-label="{label}" data-act="acct-acc-swatch" data-arg="0:0:{v}"></button>"#);
    }
    format!(
        r#"<div class="list-row bare"><div class="grow"><div class="t-title">Same as my colour</div><div class="t-small dim">Turn off to pick a different centre colour.</div></div>{}</div>
<div class="swatches mt8">{sw}</div>
<label class="field mt12"><span class="field-label">Hue</span><input type="range" class="slider hue" min="0" max="359" step="1" value="{:.0}" data-input="acct-acc-hue"></label>
<label class="field"><span class="field-label">Strength</span><input type="range" class="slider" min="0" max="100" step="1" value="{:.0}" data-input="acct-acc-sat"></label>
<label class="field"><span class="field-label">Brightness (all the way left = black)</span><input type="range" class="slider" min="0" max="100" step="1" value="{:.0}" data-input="acct-acc-val"></label>"#,
        switch(!f.accent_custom, "acct-accent-same"),
        f.acc_hue,
        f.acc_sat,
        f.acc_val
    )
}

fn form_body(f: &AccountForm) -> String {
    let tabs = format!(
        r#"<div class="segmented mt16"><button class="seg{}" data-act="acct-tab" data-arg="0">Colour</button><button class="seg{}" data-act="acct-tab" data-arg="1">Accent</button></div>"#,
        if f.tab == 0 { " on" } else { "" },
        if f.tab == 1 { " on" } else { "" }
    );
    let passwords = if f.editing {
        String::new()
    } else {
        format!(
            r#"<label class="field mt16"><span class="field-label">Password</span><span class="field-box"><input type="password" id="acct-pw" autocomplete="new-password" data-input="acct-pw" value="{}"></span></label>
<label class="field mt10"><span class="field-label">Confirm password</span><span class="field-box"><input type="password" id="acct-pw2" autocomplete="new-password" data-input="acct-pw2" data-enter="acct-save" value="{}"></span></label>
<div class="t-small dim mt6">At least 4 characters. Stored only as a secure hash.</div>"#,
            esc(&f.password),
            esc(&f.password2)
        )
    };
    let err = f.error.as_ref().map(|e| format!(r#"<div class="t-body error mt10 center-text">{}</div>"#, esc(e))).unwrap_or_default();
    // Setting up an empty server: this first account is its main one, and it picks the phrase
    // that confirms "reset all data" (shown in plain text; it's a confirmation, not a secret).
    let passwords = if f.setup {
        format!(
            r#"<div class="t-body dim mt12 center-text">Nobody is on this server yet. This first account is its main account.</div>{passwords}
<label class="field mt16"><span class="field-label">Reset password</span><span class="field-box"><input type="text" id="acct-reset" autocomplete="off" autocapitalize="off" spellcheck="false" data-input="acct-reset" value="{}"></span></label>
<div class="t-small dim mt6">Typed to confirm "Reset all data" in Settings (case-sensitive). Not a secret: your account can show it any time.</div>"#,
            esc(&f.reset_phrase)
        )
    } else {
        passwords
    };
    format!(
        r#"<div class="center-col">{}<div class="t-headline-s mt12">{}</div></div>
<label class="field mt16"><span class="field-label">Name</span><span class="field-box"><input type="text" id="acct-name" maxlength="24" autocomplete="nickname" data-input="acct-name" value="{}" placeholder="What people call you"></span></label>
{tabs}<div class="mt12">{}</div>{passwords}{err}
<div class="row center gap8 mt20"><span class="grow"></span>{}{}</div>"#,
        dot_colors(&f.color(), &f.accent(), 96, &f.name),
        if f.editing { "Your profile" } else if f.setup { "Set up this server" } else { "Create account" },
        esc(&f.name),
        if f.tab == 0 { color_tab(f) } else { accent_tab(f) },
        if f.setup { String::new() } else { btn("text", "Cancel", "acct-cancel", "") },
        btn_disabled("filled", if f.busy { "Saving…" } else if f.editing { "Save" } else if f.setup { "Set up" } else { "Create" }, "acct-save", "", f.busy)
    )
}

/// Full screen, before anyone is signed in on this device.
pub fn account_form(f: &AccountForm, desktop: bool, _gate: bool) -> String {
    format!(
        r#"<div class="gate{}" data-key="gate-acct"><div class="gate-card wide">{}</div></div>"#,
        if desktop { " d" } else { "" },
        form_body(f)
    )
}

/// As a sheet, when editing your profile.
pub fn account_overlay(f: &AccountForm, desktop: bool) -> String {
    if !f.editing {
        return String::new(); // the create form is a full screen (see `account_form`)
    }
    format!(
        r#"<div class="overlay {}" data-key="ov-account"><div class="scrim" data-act="close-overlay"></div><div class="sheet" role="dialog" aria-modal="true"><div class="grabber"></div>{}</div></div>"#,
        if desktop { "as-modal" } else { "as-sheet" },
        form_body(f)
    )
}

/// Settings: your name, colour and accent.
pub fn profile_group(a: &App) -> String {
    let Some(me) = a.repo.data.me else { return String::new() };
    let err = a.ui.profile_error.as_ref().map(|e| format!(r#"<div class="list-row t-small error">{}</div>"#, esc(e))).unwrap_or_default();
    format!(
        r#"<div class="group"><div class="section">YOUR PROFILE</div><div class="card list"><div class="list-row">{}<div class="grow px14"><div class="t-title">{}</div><div class="t-small dim">Your name, colour and accent, as everyone sees them.</div></div>{}</div>{err}</div></div>"#,
        dot(me, 40),
        esc(&me.real_name()),
        btn("tonal", "Edit", "acct-edit", "")
    )
}

/// Settings: what you call other people (only you see these).
pub fn nicknames_group(a: &App) -> String {
    let others: Vec<Person> = a.repo.data.other_people();
    if others.is_empty() {
        return String::new();
    }
    let mut rows = String::new();
    for (i, p) in others.iter().enumerate() {
        if i > 0 {
            rows.push_str(r#"<div class="divider"></div>"#);
        }
        let id = p.id();
        let nick = a.repo.data.prefs.nicknames.get(&id).cloned().unwrap_or_default();
        let _ = write!(
            rows,
            r#"<div class="list-row">{}<div class="grow px14"><div class="t-title">{}</div><span class="field-box mt4"><input type="text" maxlength="24" autocomplete="off" data-change="nick:{}" value="{}" placeholder="Nickname (only you see it)"></span></div></div>"#,
            dot(*p, 28),
            esc(&p.real_name()),
            esc(&id),
            esc(&nick)
        );
    }
    format!(r#"<div class="group"><div class="section">NICKNAMES</div><div class="card list">{rows}</div></div>"#)
}
