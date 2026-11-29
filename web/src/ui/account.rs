//! "Who's this?" (pick your account or create one) and the password screen.

use super::*;
use crate::app::App;
use crate::model::Person;
use super::esc;

pub fn picker(a: &App, desktop: bool) -> String {
    let mut people = String::new();
    for p in Person::all() {
        let note = if p.has_password() {
            String::new()
        } else {
            r#"<span class="t-small error">No password. Please reset your password.</span>"#.to_string()
        };
        people.push_str(&format!(
            r#"<button class="choice" data-act="pick" data-arg="{}">{}<span class="t-title">{}</span>{note}</button>"#,
            esc(&p.id()),
            dot(p, 72),
            esc(&p.real_name())
        ));
    }
    let empty = if people.is_empty() {
        let msg = if a.status.connection == crate::sync::Connection::Online {
            "No accounts yet. Create the first one."
        } else {
            "Connecting to the server…"
        };
        format!(r#"<div class="t-body dim center-text">{msg}</div>"#)
    } else {
        String::new()
    };
    format!(
        r#"<div class="gate{}" data-key="gate-pick"><div class="gate-card"><div class="t-headline">Who's this?</div><div class="t-body dim mt8 center-text">Pick your name. Your schedule syncs to every device you sign in on.</div><div class="choices mt24">{people}</div>{empty}<button class="btn tonal mt24" data-act="acct-new">Create account</button></div></div>"#,
        if desktop { " d" } else { "" }
    )
}

pub fn password(a: &App, me: Person, has_password: bool, desktop: bool) -> String {
    let setup = !has_password;
    let busy = a.ui.password_busy;
    let confirm = if setup {
        format!(
            r#"<label class="field mt10"><span class="field-label">Confirm password</span><span class="field-box"><input type="password" id="pw2" autocomplete="new-password" data-input="pw2" data-enter="pw-submit" value="{}"></span></label>"#,
            esc(&a.ui.password2)
        )
    } else {
        String::new()
    };
    let note = if setup {
        r#"<div class="note-bar mt16">This account has no password. Please reset your password: create a new one below.</div>"#
    } else {
        ""
    };
    let err = a.ui.password_error.as_ref().map(|e| format!(r#"<div class="t-body error mt10 center-text">{}</div>"#, esc(e))).unwrap_or_default();
    format!(
        r#"<div class="gate{}" data-key="gate-pw"><div class="gate-card">{note}{}<div class="t-headline-s mt16 center-text">{}</div><div class="t-body dim mt8 center-text">{}</div>
<label class="field mt24"><span class="field-label">Password</span><span class="field-box"><input type="password" id="pw" autocomplete="{}" data-input="pw" data-enter="pw-submit" value="{}"></span></label>{confirm}{err}
<button class="btn filled full mt20" data-act="pw-submit"{}>{}</button>
<button class="btn text full mt8" data-act="pw-skip">Use offline for now</button>
<button class="btn text full" data-act="pw-switch">Not {}? Switch person</button></div></div>"#,
        if desktop { " d" } else { "" },
        dot(me, 64),
        if setup { format!("Hi {}! Create a password", esc(&me.real_name())) } else { format!("Welcome back, {}", esc(&me.real_name())) },
        format!(
            "{}{}",
            if setup { "You'll use it to sign in on any of your devices." } else { "Enter your password to sync this device." },
            if a.status.auth_server.is_empty() { "" } else { " This site's server can't be reached right now, so this is for the backup server." }
        ),
        if setup { "new-password" } else { "current-password" },
        esc(&a.ui.password),
        if busy { " disabled" } else { "" },
        if busy { r#"<span class="spinner"></span>"# } else if setup { "Create password" } else { "Sign in" },
        esc(&me.real_name())
    )
}
