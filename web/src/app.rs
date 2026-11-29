//! Global app state. Everything runs on the browser's single thread, so state lives in one
//! thread-local `RefCell`. Never hold a borrow across an `.await`.

use crate::browser::{self, local_now, storage_get, storage_set};
use crate::model::{DayPlan, Person};
use crate::push::PushState;
use crate::store::Repo;
use crate::sync::{SavedSync, Status};
use crate::time::Day;
use std::cell::RefCell;

const DATA_KEY: &str = "sz.data.v1";

#[derive(Clone, Copy, PartialEq, Debug)]
pub enum Route {
    Home,
    Settings,
    Inbox,
    Pay,
}

/// What the clock panel is setting.
#[derive(Clone, Copy, PartialEq, Debug)]
pub enum ClockTarget {
    EditorStart,
    EditorEnd,
    WeeklyPrompt,
    BreakStart,
    OcrStart(usize),
    OcrEnd(usize),
    /// Tapped Start on today's card: when did you clock in?
    ClockIn(Day),
    /// Tapped End: when did you clock out?
    ClockOut(Day),
}

/// Adding a debt on the Pay tab.
#[derive(Clone, PartialEq, Debug, Default)]
pub struct DebtForm {
    /// Account id, or "" for someone without an account (then `name`).
    pub with: String,
    pub name: String,
    /// "owe" (I owe them) or "owed" (they owe me).
    pub dir: String,
    pub amount: String,
    pub note: String,
    pub error: Option<String>,
    pub busy: bool,
}

/// The clock panel: Android-style dial or iOS-style wheels (same time either way).
#[derive(Clone, Copy, PartialEq, Debug)]
pub struct ClockPicker {
    pub target: ClockTarget,
    /// 0..23
    pub hour: u32,
    /// 0..59
    pub minute: u32,
    /// Dial only: picking minutes (after the hour).
    pub minutes_phase: bool,
    /// Shift times: only 5:00 AM to 2:00 AM are allowed.
    pub work_range: bool,
    /// Dial hand angle in degrees, kept continuous (it may pass 360) so it always turns the short way.
    pub hand: f64,
}

/// Create-account form, also used to edit your own profile.
#[derive(Clone, PartialEq, Debug, Default)]
pub struct AccountForm {
    pub editing: bool,
    pub name: String,
    /// Main colour as hue (0..360) and saturation (0..100), always at full brightness.
    pub hue: f64,
    pub sat: f64,
    /// Accent: same as the main colour unless changed.
    pub accent_custom: bool,
    pub acc_hue: f64,
    pub acc_sat: f64,
    /// Brightness 0..100 (0 = black).
    pub acc_val: f64,
    /// 0 = colour tab, 1 = accent tab.
    pub tab: u8,
    pub password: String,
    pub password2: String,
    pub error: Option<String>,
    pub busy: bool,
    /// Setting up an empty server: this is its main account, and it picks the reset password.
    pub setup: bool,
    pub reset_phrase: String,
}

/// One day read from a schedule photo, for checking before saving.
#[derive(Clone, PartialEq, Debug)]
pub struct OcrDay {
    pub date: Day,
    pub mode: EditMode,
    pub start: i32,
    pub end: i32,
    /// What was read for that day.
    pub text: String,
    /// Include this day when saving.
    pub keep: bool,
}

/// The experimental schedule-photo import.
#[derive(Clone, PartialEq, Debug, Default)]
pub struct OcrSheet {
    /// Monday of the week being imported.
    pub week: Option<Day>,
    pub name: String,
    pub busy: bool,
    pub error: Option<String>,
    /// Set once the photo was read.
    pub days: Vec<OcrDay>,
}

/// Writing a new carpool request/offer in the carpool sheet.
#[derive(Clone, PartialEq, Debug)]
pub struct Compose {
    pub dir: crate::model::Dir,
    /// "request" (I need a ride) or "offer" (I can drive)
    pub kind: &'static str,
    pub to: Vec<Person>,
    pub note: String,
}

/// The carpool sheet for one day (both directions).
#[derive(Clone, PartialEq, Debug)]
pub struct CarpoolSheet {
    pub date: Day,
    pub compose: Option<Compose>,
    pub busy: bool,
    pub error: Option<String>,
}

#[derive(Clone, Copy, PartialEq, Debug)]
pub enum EditMode {
    Work,
    Off,
    Unset,
}

#[derive(Clone, Copy, PartialEq, Debug)]
pub enum Pick {
    Start,
    End,
}

#[derive(Clone, PartialEq, Debug)]
pub struct Editor {
    pub date: Day,
    pub mode: EditMode,
    pub start: i32,
    pub end: i32,
    pub reminder: bool,
    pub picking: Option<Pick>,
}

#[derive(Clone, Copy, PartialEq, Debug)]
pub enum Confirm {
    CopyWeek { from: Day, to: Day },
    ClearWeek(Day),
    ClearAll,
    SignOut,
    InstallHelp,
}

#[derive(Clone, Debug, Default)]
pub struct Ui {
    pub stack: Vec<Route>,
    pub editor: Option<Editor>,
    pub comparing: Option<Day>,
    pub confirm: Option<Confirm>,
    pub menu_open: bool,
    pub desktop: bool,
    pub password: String,
    pub password2: String,
    pub password_error: Option<String>,
    pub password_busy: bool,
    pub rate_text: String,
    pub install_dismissed: bool,
    pub server_version: Option<String>,
    pub carpool: Option<CarpoolSheet>,
    /// The backup-server field in Settings, as typed.
    pub backup_text: String,
    pub clock: Option<ClockPicker>,
    pub account: Option<AccountForm>,
    pub ocr: Option<OcrSheet>,
    /// Theme picker: which base tab is open.
    pub theme_tab: Option<&'static str>,
    pub profile_error: Option<String>,
    /// A one-off message on Today (e.g. "that break is already over").
    pub notice: Option<String>,
    /// Pay tab: which week the summary shows (0 = this week).
    pub pay_week: i32,
    pub debt: Option<DebtForm>,
    /// "Reset all data": the typed phrase, the phrase being shown, progress.
    pub reset_text: String,
    pub reset_error: Option<String>,
    pub reset_busy: bool,
    pub show_phrase: Option<String>,
    /// The server has no accounts yet: show the setup screen.
    pub setup_needed: bool,
    /// "Change of plans" sheet for this work day (sick, called off, picked up a shift...).
    pub plans: Option<Day>,
    /// The shift a "not going in" replaced, so it can be put back.
    pub plans_undo: Option<(Day, DayPlan)>,
}

impl Ui {
    pub fn route(&self) -> Route {
        *self.stack.last().unwrap_or(&Route::Home)
    }
}

pub struct App {
    pub repo: Repo,
    pub saved: SavedSync,
    pub status: Status,
    pub ui: Ui,
    pub push: PushState,
}

thread_local! {
    static APP: RefCell<Option<App>> = const { RefCell::new(None) };
}

pub fn init() {
    let repo = Repo::load(storage_get(DATA_KEY).as_deref(), local_now().day());
    let saved = SavedSync::load();
    crate::model::set_people(&repo.data.users, &repo.data.prefs.nicknames);
    let rate_text = repo.data.prefs.hourly_rate.map(|r| format!("{r:.2}")).unwrap_or_default();
    let status = Status::initial(&repo, &saved);
    let ui = Ui {
        stack: vec![Route::Home],
        rate_text,
        backup_text: saved.secondary.clone(),
        install_dismissed: storage_get("sz.installDismissed").is_some(),
        ..Default::default()
    };
    APP.with(|a| *a.borrow_mut() = Some(App { repo, saved, status, ui, push: PushState::load() }));
}

pub fn with<R>(f: impl FnOnce(&App) -> R) -> R {
    APP.with(|a| f(a.borrow().as_ref().expect("app not initialised")))
}

pub fn with_mut<R>(f: impl FnOnce(&mut App) -> R) -> R {
    APP.with(|a| f(a.borrow_mut().as_mut().expect("app not initialised")))
}

/// Saves local data and asks for a redraw. Call after any change to `repo`.
pub fn commit() {
    with(|a| storage_set(DATA_KEY, &a.repo.to_json()));
    crate::push::schedule_sync_soon();
    crate::dom::request_render();
}

/// A change to the schedule itself: save, then upload right away.
pub fn commit_schedule() {
    with_mut(|a| a.status.pending = a.repo.has_pending_uploads());
    commit();
    crate::sync::push_soon();
}

// ---- edits shared by several screens --------------------------------------------------------

pub fn toggle_reminder(d: Day, on: bool) {
    if on {
        crate::push::ensure_enabled_from_gesture();
    }
    with_mut(|a| a.repo.set_reminder(d, on));
    commit();
}

pub fn save_editor(next: bool) {
    let Some(ed) = with(|a| a.ui.editor.clone()) else { return };
    let plan = match ed.mode {
        EditMode::Work => Some(DayPlan::Work { start: ed.start, end: ed.end }),
        EditMode::Off => Some(DayPlan::Off),
        EditMode::Unset => None,
    };
    let now = local_now();
    with_mut(|a| {
        a.repo.set_plan(ed.date, plan, crate::sync::edit_time());
        if let (Some(DayPlan::Work { .. }), Some(at)) = (plan, a.repo.data.reminder_time(ed.date)) {
            if at > now && ed.reminder != a.repo.data.reminder_enabled(ed.date) {
                a.repo.set_reminder(ed.date, ed.reminder);
            }
        }
    });
    if ed.reminder && plan.is_some() {
        crate::push::ensure_enabled_from_gesture();
    }
    commit_schedule();
    if next {
        open_editor(ed.date.plus(1));
    } else {
        with_mut(|a| a.ui.editor = None);
    }
}

pub fn open_editor(d: Day) {
    with_mut(|a| {
        let data = &a.repo.data;
        let existing = data.plan(d);
        let suggested = data
            .recent_shifts(1)
            .first()
            .copied()
            .unwrap_or((crate::model::work_time::DEFAULT_START, crate::model::work_time::DEFAULT_START + crate::model::work_time::DEFAULT_LENGTH));
        let (start, end) = existing.and_then(DayPlan::work).unwrap_or(suggested);
        a.ui.editor = Some(Editor {
            date: d,
            mode: if existing == Some(DayPlan::Off) { EditMode::Off } else { EditMode::Work },
            start,
            end,
            reminder: data.reminder_enabled(d),
            picking: None,
        });
        a.ui.comparing = None;
    });
    crate::dom::request_render();
}

pub fn me() -> Option<Person> {
    with(|a| a.repo.data.me)
}

pub fn dismiss_install() {
    storage_set("sz.installDismissed", "1");
    with_mut(|a| a.ui.install_dismissed = true);
    crate::dom::request_render();
}

pub fn is_ios() -> bool {
    browser::glue_bool("szIsIOS")
}

pub fn is_standalone() -> bool {
    browser::glue_bool("szIsStandalone")
}
