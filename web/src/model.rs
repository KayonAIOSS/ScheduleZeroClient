//! Same data model and rules as the Android app (`data/Models.kt`).

use crate::time::{Day, LocalTime};
use serde::{Deserialize, Serialize};
use std::cell::RefCell;
use std::collections::BTreeMap;

/// An account, as the server lists it.
#[derive(Clone, PartialEq, Debug, Default, Serialize, Deserialize)]
#[serde(default, rename_all = "camelCase")]
pub struct User {
    pub id: String,
    pub name: String,
    /// Main colour (the big circle).
    pub color: String,
    /// Accent (the small inner circle).
    pub accent: String,
    pub has_password: bool,
    /// The server's main account: the only one that may reset all data (not shown anywhere).
    pub owner: bool,
}

/// Money owed, as the server keeps it. `dir` is from the side of the person who added it (`by`):
/// "owe" = they owe, "owed" = they are owed. `with` is the other account, or empty with `name` for
/// someone without one.
#[derive(Clone, PartialEq, Debug, Default, Serialize, Deserialize)]
#[serde(default)]
pub struct Debt {
    pub id: String,
    pub by: String,
    pub with: String,
    pub name: String,
    pub dir: String,
    pub amount: f64,
    pub note: String,
    pub created: i64,
    pub updated: i64,
    pub paid: i64,
    pub deleted: i64,
}

impl Debt {
    /// From `me`'s side: true when I owe.
    pub fn i_owe(&self, me: &str) -> bool {
        (self.by == me) == (self.dir == "owe")
    }

    /// Who the other side is, from `me`'s side: (account, or None with a free-text name).
    pub fn other(&self, me: &str) -> (Option<String>, String) {
        if self.by == me {
            if self.with.is_empty() { (None, self.name.clone()) } else { (Some(self.with.clone()), String::new()) }
        } else {
            (Some(self.by.clone()), String::new())
        }
    }
}

thread_local! {
    /// Every person id seen so far; a `Person` is an index into this list.
    static IDS: RefCell<Vec<String>> = const { RefCell::new(Vec::new()) };
    /// Accounts from the server, in the server's order.
    static USERS: RefCell<Vec<User>> = const { RefCell::new(Vec::new()) };
    /// My nicknames for other people.
    static NICKS: RefCell<BTreeMap<String, String>> = const { RefCell::new(BTreeMap::new()) };
}

/// Updates who exists and what I call them. Call whenever `AppData::users` or the nicknames change.
pub fn set_people(users: &[User], nicknames: &BTreeMap<String, String>) {
    for u in users {
        Person::of(&u.id);
    }
    USERS.with(|x| *x.borrow_mut() = users.to_vec());
    NICKS.with(|x| *x.borrow_mut() = nicknames.clone());
}

/// One person (account). Small and copyable; names and colours come from the account list.
#[derive(Clone, Copy, PartialEq, Eq, PartialOrd, Ord, Hash, Debug)]
pub struct Person(u32);

impl Person {
    /// The person with this id (whether or not the account list has arrived yet).
    pub fn of(id: &str) -> Person {
        IDS.with(|ids| {
            let mut ids = ids.borrow_mut();
            match ids.iter().position(|x| x == id) {
                Some(i) => Person(i as u32),
                None => {
                    ids.push(id.to_string());
                    Person(ids.len() as u32 - 1)
                }
            }
        })
    }

    /// The person with this id, if that account exists.
    pub fn from_id(id: &str) -> Option<Person> {
        USERS.with(|u| u.borrow().iter().any(|x| x.id == id)).then(|| Person::of(id))
    }

    /// Everyone, in the server's order.
    pub fn all() -> Vec<Person> {
        let ids: Vec<String> = USERS.with(|u| u.borrow().iter().map(|x| x.id.clone()).collect());
        ids.iter().map(|id| Person::of(id)).collect()
    }

    pub fn id(self) -> String {
        IDS.with(|ids| ids.borrow().get(self.0 as usize).cloned().unwrap_or_default())
    }

    pub fn user(self) -> Option<User> {
        let id = self.id();
        USERS.with(|u| u.borrow().iter().find(|x| x.id == id).cloned())
    }

    /// The account's own name.
    pub fn real_name(self) -> String {
        self.user().map(|u| u.name).filter(|n| !n.is_empty()).unwrap_or_else(|| "Someone".into())
    }

    /// What I call them: my nickname for them, or their name.
    pub fn name(self) -> String {
        let id = self.id();
        NICKS.with(|n| n.borrow().get(&id).cloned()).filter(|n| !n.is_empty()).unwrap_or_else(|| self.real_name())
    }

    pub fn color(self) -> String {
        self.user().map(|u| u.color).filter(|c| !c.is_empty()).unwrap_or_else(|| "#9E9E9E".into())
    }

    pub fn accent(self) -> String {
        self.user().map(|u| u.accent).filter(|c| !c.is_empty()).unwrap_or_else(|| self.color())
    }

    pub fn has_password(self) -> bool {
        self.user().map(|u| u.has_password).unwrap_or(true)
    }
}

impl Serialize for Person {
    fn serialize<S: serde::Serializer>(&self, s: S) -> Result<S::Ok, S::Error> {
        s.serialize_str(&self.id())
    }
}

impl<'de> Deserialize<'de> for Person {
    fn deserialize<D: serde::Deserializer<'de>>(d: D) -> Result<Person, D::Error> {
        let id = String::deserialize(d)?;
        Ok(Person::of(&id))
    }
}

/// Account-wide preferences: saved on the server, so they follow the person to every device.
#[derive(Clone, PartialEq, Debug, Serialize, Deserialize)]
#[serde(default, rename_all = "camelCase")]
pub struct Prefs {
    /// When these were last changed (server clock). The most recent change wins.
    pub updated: i64,
    /// "base:accent:style", see themes.rs.
    pub theme: String,
    /// My names for other people, by their id.
    pub nicknames: BTreeMap<String, String>,
    pub hourly_rate: Option<f64>,
    /// Rough share of pay taken by tax, in percent (None = the default guess).
    pub tax_rate: Option<f64>,
    /// "android" (dial) or "ios" (wheels).
    pub clock_style: String,
    /// My name as printed on the paper schedule (for the photo import).
    pub schedule_name: String,
}

impl Default for Prefs {
    fn default() -> Self {
        Prefs { updated: 0, theme: String::new(), nicknames: BTreeMap::new(), hourly_rate: None, tax_rate: None,
                clock_style: "android".into(), schedule_name: String::new() }
    }
}

/// A break in progress (this device only). Times are Unix ms.
#[derive(Clone, PartialEq, Debug, Default, Serialize, Deserialize)]
#[serde(default, rename_all = "camelCase")]
pub struct BreakState {
    pub start: i64,
    pub end: i64,
    /// 0 green, 1 yellow (< 5 min), 2 red (<= 1 min). Never goes back down, even when extended.
    pub stage: u8,
}

impl BreakState {
    pub const LENGTH_MS: i64 = 30 * 60_000;

    /// The colour stage right now: the stage reached so far, or later if time ran down.
    pub fn stage_at(&self, now_ms: i64) -> u8 {
        let left = self.end - now_ms;
        let by_time = if left <= 60_000 { 2 } else if left < 5 * 60_000 { 1 } else { 0 };
        self.stage.max(by_time)
    }
}

pub mod work_time {
    /// 5:00 AM. Shifts run from 5 AM to 2 AM the next morning.
    pub const MIN: i32 = 5 * 60;
    pub const MAX: i32 = 26 * 60;
    pub const STEP: i32 = 15;
    pub const DEFAULT_START: i32 = 16 * 60;
    pub const DEFAULT_LENGTH: i32 = 8 * 60;

    pub fn options() -> impl Iterator<Item = i32> {
        (MIN..=MAX).step_by(STEP as usize)
    }

    pub fn is_next_day(minutes: i32) -> bool {
        minutes >= 24 * 60
    }
}

#[derive(Clone, Copy, PartialEq, Eq, Hash, Debug, Serialize, Deserialize)]
#[serde(tag = "t", rename_all = "lowercase")]
pub enum DayPlan {
    Work { start: i32, end: i32 },
    Off,
}

impl DayPlan {
    pub fn work(self) -> Option<(i32, i32)> {
        match self {
            DayPlan::Work { start, end } => Some((start, end)),
            DayPlan::Off => None,
        }
    }
}

/// The tax guess when none is set: a rough figure for a part-time paycheck (federal, state and
/// payroll taxes together). Only for a simple after-tax estimate.
pub const DEFAULT_TAX: f64 = 15.0;

impl Prefs {
    pub fn tax(&self) -> f64 {
        self.tax_rate.unwrap_or(DEFAULT_TAX)
    }
    /// Pay after the tax guess.
    pub fn after_tax(&self, gross: f64) -> f64 {
        gross * (1.0 - self.tax() / 100.0)
    }
}

pub const LEAD_MIN: i32 = 15;
pub const LEAD_MAX: i32 = 180;
pub const LEAD_STEP: i32 = 15;

#[derive(Clone, PartialEq, Debug, Serialize, Deserialize)]
#[serde(default, rename_all = "camelCase")]
pub struct Settings {
    pub dark_mode: bool,
    pub use24h: bool,
    pub default_reminders: bool,
    pub reminder_lead_minutes: i32,
    pub commute_minutes: i32,
    pub weekly_prompt: bool,
    /// Minutes after midnight on Sunday for the "enter your schedule" prompt.
    pub weekly_prompt_minutes: i32,
    /// Notify about carpool requests, offers and answers.
    pub carpool_notifications: bool,
    /// Ask "carpool?" when someone starts or ends work at about the same time as you.
    pub suggest_carpools: bool,
    /// How close start/end times must be to count as a carpool match, in minutes (0 = same time).
    pub carpool_window: i32,
    /// Shift reminders mention who you're riding with.
    pub carpool_in_reminders: bool,
}

pub const CARPOOL_WINDOWS: [i32; 4] = [0, 15, 30, 60];

impl Default for Settings {
    fn default() -> Self {
        Settings {
            dark_mode: true,
            use24h: false,
            default_reminders: false,
            reminder_lead_minutes: 60,
            commute_minutes: 30,
            weekly_prompt: false,
            weekly_prompt_minutes: 10 * 60,
            carpool_notifications: true,
            suggest_carpools: true,
            carpool_window: 0,
            carpool_in_reminders: true,
        }
    }
}

/// To work, or home from work. The two are independent carpools.
#[derive(Clone, Copy, PartialEq, Eq, Debug)]
pub enum Dir {
    To,
    From,
}

impl Dir {
    pub fn id(self) -> &'static str {
        match self {
            Dir::To => "to",
            Dir::From => "from",
        }
    }
    pub fn parse(s: &str) -> Option<Dir> {
        match s {
            "to" => Some(Dir::To),
            "from" => Some(Dir::From),
            _ => None,
        }
    }
    pub fn words(self) -> &'static str {
        match self {
            Dir::To => "to work",
            Dir::From => "home from work",
        }
    }
    pub fn title(self) -> &'static str {
        match self {
            Dir::To => "To work",
            Dir::From => "Home from work",
        }
    }
}

#[derive(Clone, PartialEq, Debug, Default, Serialize, Deserialize)]
#[serde(default)]
pub struct Answer {
    pub answer: String,
    pub at: i64,
}

/// A ride request ("can someone drive me?") or offer ("I can drive you"), as the server keeps it.
#[derive(Clone, PartialEq, Debug, Default, Serialize, Deserialize)]
#[serde(default)]
pub struct Carpool {
    pub id: String,
    pub from: String,
    /// "request" or "offer"
    pub kind: String,
    pub day: String,
    pub dir: String,
    pub to: Vec<String>,
    pub note: String,
    pub created: i64,
    pub cancelled: i64,
    pub responses: BTreeMap<String, Answer>,
}

impl Carpool {
    pub fn day(&self) -> Option<Day> {
        Day::parse_iso(&self.day)
    }
    pub fn direction(&self) -> Option<Dir> {
        Dir::parse(&self.dir)
    }
    pub fn sender(&self) -> Option<Person> {
        (!self.from.is_empty()).then(|| Person::of(&self.from))
    }
    pub fn recipients(&self) -> Vec<Person> {
        self.to.iter().map(|p| Person::of(p)).collect()
    }
    pub fn answer(&self, p: Person) -> Option<&str> {
        self.responses.get(&p.id()).map(|a| a.answer.as_str())
    }
    pub fn involves(&self, p: Person) -> bool {
        let id = p.id();
        self.from == id || self.to.iter().any(|t| *t == id)
    }
    pub fn is_request(&self) -> bool {
        self.kind == "request"
    }
    /// Who drives whom, for accepted answers: (driver, rider).
    pub fn rides(&self) -> Vec<(Person, Person)> {
        let Some(sender) = self.sender() else { return vec![] };
        if self.cancelled > 0 {
            return vec![];
        }
        self.recipients()
            .into_iter()
            .filter(|p| self.answer(*p) == Some("yes"))
            .map(|p| if self.is_request() { (p, sender) } else { (sender, p) })
            .collect()
    }
}

/// One inbox message (carpool request, offer, answer or cancellation).
#[derive(Clone, PartialEq, Debug, Default, Serialize, Deserialize)]
#[serde(default)]
pub struct InboxMessage {
    pub id: String,
    pub from: String,
    pub kind: String,
    pub carpool: String,
    pub title: String,
    pub body: String,
    pub created: i64,
    pub read: i64,
}

#[derive(Clone, PartialEq, Debug, Default, Serialize, Deserialize)]
#[serde(default, rename_all = "camelCase")]
pub struct AppData {
    /// This device's person's days, keyed by epoch day.
    pub plans: BTreeMap<i32, DayPlan>,
    /// Per-day reminder choice. Missing = follow `settings.default_reminders`.
    pub reminder_overrides: BTreeMap<i32, bool>,
    pub settings: Settings,
    /// Who this device is signed in as (None until chosen).
    pub me: Option<Person>,
    /// Everyone else's schedules as last received from the server.
    pub others: BTreeMap<Person, BTreeMap<i32, DayPlan>>,
    /// Everyone's accounts (names, colours), as last received from the server.
    pub users: Vec<User>,
    /// My account-wide preferences, and whether a change here hasn't reached the server yet.
    pub prefs: Prefs,
    pub prefs_pending: bool,
    /// A break in progress on this device.
    pub break_state: Option<BreakState>,
    /// Debts I'm in, as last received from the server.
    pub debts: Vec<Debt>,
    /// Everyone's carpools, as last received from the server.
    pub carpools: Vec<Carpool>,
    /// This person's messages, newest first.
    pub inbox: Vec<InboxMessage>,
    /// "Carpool?" suggestions this device said "Not now" to ("<epoch day>:<to|from>").
    pub dismissed_suggestions: std::collections::BTreeSet<String>,
}

impl AppData {
    /// This device's account is the server's main account (may reset all data).
    pub fn is_owner(&self) -> bool {
        let Some(me) = self.me else { return false };
        let id = me.id();
        self.users.iter().any(|u| u.id == id && u.owner)
    }

    pub fn plan(&self, d: Day) -> Option<DayPlan> {
        self.plans.get(&d.0).copied()
    }

    /// Other people working on `d`, in fixed order.
    pub fn others_working(&self, d: Day) -> Vec<Person> {
        Person::all()
            .into_iter()
            .filter(|p| Some(*p) != self.me && matches!(self.plan_for(*p, d), Some(DayPlan::Work { .. })))
            .collect()
    }

    pub fn plan_for(&self, p: Person, d: Day) -> Option<DayPlan> {
        if Some(p) == self.me {
            self.plan(d)
        } else {
            self.others.get(&p).and_then(|days| days.get(&d.0)).copied()
        }
    }

    /// Everyone except me.
    pub fn other_people(&self) -> Vec<Person> {
        Person::all().into_iter().filter(|p| Some(*p) != self.me).collect()
    }

    /// Minutes worked between `from` and `to` (local times), from the shifts entered.
    pub fn minutes_worked(&self, from: LocalTime, to: LocalTime) -> i64 {
        let mut total = 0;
        let mut d = from.day().plus(-1);
        while d <= to.day() {
            if let Some((s, e)) = self.work_plan(d) {
                let (a, b) = (d.at(s).max(from), d.at(e).min(to));
                if b > a {
                    total += (b.0 - a.0) / 60;
                }
            }
            d = d.plus(1);
        }
        total
    }

    pub fn reminder_enabled(&self, d: Day) -> bool {
        self.reminder_overrides.get(&d.0).copied().unwrap_or(self.settings.default_reminders)
    }

    pub fn work_plan(&self, d: Day) -> Option<(i32, i32)> {
        self.plan(d).and_then(DayPlan::work)
    }

    pub fn shift_start(&self, d: Day) -> Option<LocalTime> {
        self.work_plan(d).map(|(s, _)| d.at(s))
    }

    pub fn shift_end(&self, d: Day) -> Option<LocalTime> {
        self.work_plan(d).map(|(_, e)| d.at(e))
    }

    pub fn leave_time(&self, d: Day) -> Option<LocalTime> {
        self.shift_start(d).map(|t| t.plus_minutes(-(self.settings.commute_minutes as i64)))
    }

    pub fn home_time(&self, d: Day) -> Option<LocalTime> {
        self.shift_end(d).map(|t| t.plus_minutes(self.settings.commute_minutes as i64))
    }

    pub fn reminder_time(&self, d: Day) -> Option<LocalTime> {
        self.shift_start(d).map(|t| t.plus_minutes(-(self.settings.reminder_lead_minutes as i64)))
    }

    pub fn week_days(week_start: Day) -> [Day; 7] {
        std::array::from_fn(|i| week_start.plus(i as i32))
    }

    pub fn has_any_entry(&self, week_start: Day) -> bool {
        Self::week_days(week_start).iter().any(|d| self.plans.contains_key(&d.0))
    }

    pub fn week_minutes(&self, week_start: Day) -> i32 {
        Self::week_days(week_start).iter().filter_map(|d| self.work_plan(*d)).map(|(s, e)| e - s).sum()
    }

    pub fn week_shift_count(&self, week_start: Day) -> usize {
        Self::week_days(week_start).iter().filter(|d| self.work_plan(**d).is_some()).count()
    }

    /// The work day that "now" belongs to. Right after midnight, if yesterday's shift is still
    /// running (or you're still driving home from it) it is still yesterday's work day.
    pub fn active_work_date(&self, now: LocalTime) -> Day {
        let today = now.day();
        let yesterday = today.plus(-1);
        match self.home_time(yesterday) {
            Some(home) if now < home => yesterday,
            _ => today,
        }
    }

    /// Other people whose start (to work) or end (home) is within the carpool window of mine.
    /// Empty if I'm not working that day.
    pub fn carpool_matches(&self, d: Day, dir: Dir) -> Vec<Person> {
        let Some((ms, me_end)) = self.work_plan(d) else { return vec![] };
        let mine = if dir == Dir::To { ms } else { me_end };
        Person::all()
            .into_iter()
            .filter(|p| Some(*p) != self.me)
            .filter(|p| match self.plan_for(*p, d).and_then(DayPlan::work) {
                Some((s, e)) => ((if dir == Dir::To { s } else { e }) - mine).abs() <= self.settings.carpool_window,
                None => false,
            })
            .collect()
    }

    /// Carpools on this day and direction that involve me (newest first), cancelled ones included.
    pub fn carpools_for(&self, d: Day, dir: Dir) -> Vec<&Carpool> {
        let Some(me) = self.me else { return vec![] };
        let iso = d.iso();
        let mut v: Vec<&Carpool> =
            self.carpools.iter().filter(|c| c.day == iso && c.dir == dir.id() && c.involves(me)).collect();
        v.sort_by(|a, b| b.created.cmp(&a.created));
        v
    }

    /// Something to show for this day/direction: a live (not cancelled) carpool involving me.
    pub fn has_active_carpool(&self, d: Day, dir: Dir) -> bool {
        self.carpools_for(d, dir).iter().any(|c| c.cancelled == 0)
    }

    /// "Samuel drives you", "You drive Autism", for accepted carpools on this day/direction.
    pub fn ride_summary(&self, d: Day, dir: Dir) -> Option<String> {
        let me = self.me?;
        let mut parts = Vec::new();
        for c in self.carpools_for(d, dir) {
            for (driver, rider) in c.rides() {
                if driver == me {
                    parts.push(format!("You drive {}", rider.name()));
                } else if rider == me {
                    parts.push(format!("{} drives you", driver.name()));
                }
            }
        }
        parts.dedup();
        (!parts.is_empty()).then(|| parts.join(", "))
    }

    /// Carpools waiting for my answer.
    pub fn carpools_awaiting_me(&self) -> usize {
        let Some(me) = self.me else { return 0 };
        let id = me.id();
        self.carpools.iter().filter(|c| c.cancelled == 0 && c.to.iter().any(|t| *t == id) && c.answer(me).is_none()).count()
    }

    /// My open carpools (requests + offers) from today on. The server allows 3.
    pub fn my_open_carpools(&self, today: Day) -> Vec<&Carpool> {
        let Some(me) = self.me else { return vec![] };
        let (id, iso) = (me.id(), today.iso());
        self.carpools.iter().filter(|c| c.from == id && c.cancelled == 0 && c.day >= iso).collect()
    }

    pub fn unread_count(&self) -> usize {
        self.inbox.iter().filter(|m| m.read == 0).count()
    }

    /// Most frequently used shifts, for one-tap entry.
    pub fn recent_shifts(&self, limit: usize) -> Vec<(i32, i32)> {
        let mut counts: Vec<((i32, i32), usize)> = Vec::new();
        for plan in self.plans.values() {
            if let Some(w) = plan.work() {
                match counts.iter_mut().find(|(k, _)| *k == w) {
                    Some(entry) => entry.1 += 1,
                    None => counts.push((w, 1)),
                }
            }
        }
        counts.sort_by(|a, b| b.1.cmp(&a.1)); // stable: ties keep first-seen order
        counts.into_iter().take(limit).map(|(k, _)| k).collect()
    }
}

#[cfg(test)]
pub(crate) mod tests {
    use super::*;

    pub fn people() -> (Person, Person, Person) {
        let users: Vec<User> = ["ann", "ben", "cat"]
            .iter()
            .map(|id| User { id: id.to_string(), name: id[..1].to_uppercase() + &id[1..], color: "#FF0000".into(), ..Default::default() })
            .collect();
        set_people(&users, &BTreeMap::new());
        (Person::of("ann"), Person::of("ben"), Person::of("cat"))
    }

    fn data() -> AppData {
        let (ann, ben, cat) = people();
        let mut d = AppData { me: Some(cat), ..Default::default() };
        let mon = Day::from_ymd(2026, 11, 23);
        d.plans.insert(mon.0, DayPlan::Work { start: 960, end: 1440 });
        d.plans.insert(mon.plus(1).0, DayPlan::Off);
        d.plans.insert(mon.plus(2).0, DayPlan::Work { start: 1020, end: 1530 });
        d.plans.insert(mon.plus(3).0, DayPlan::Work { start: 960, end: 1440 });
        d.others.entry(ann).or_default().insert(mon.0, DayPlan::Work { start: 900, end: 1380 });
        d.others.entry(ben).or_default().insert(mon.0, DayPlan::Off);
        d
    }

    #[test]
    fn week_math() {
        let d = data();
        let mon = Day::from_ymd(2026, 11, 23);
        assert_eq!(d.week_minutes(mon), 480 + 510 + 480);
        assert_eq!(d.week_shift_count(mon), 3);
        assert!(d.has_any_entry(mon));
        assert!(!d.has_any_entry(mon.plus(7)));
        assert_eq!(d.others_working(mon), vec![Person::of("ann")]);
        assert_eq!(d.recent_shifts(4), vec![(960, 1440), (1020, 1530)]);
    }

    #[test]
    fn times_and_carry_over() {
        let d = data();
        let wed = Day::from_ymd(2026, 11, 25);
        assert_eq!(d.leave_time(wed), Some(wed.at(1020 - 30)));
        assert_eq!(d.home_time(wed), Some(wed.at(1530 + 30)));
        assert_eq!(d.reminder_time(wed), Some(wed.at(1020 - 60)));
        // 1:45 AM Thursday: Wednesday's shift (ends 1:30, home 2:00) is still the active work day.
        assert_eq!(d.active_work_date(wed.plus(1).at(105)), wed);
        assert_eq!(d.active_work_date(wed.plus(1).at(125)), wed.plus(1));
    }

    #[test]
    fn reminders_follow_default_unless_overridden() {
        let mut d = data();
        let mon = Day::from_ymd(2026, 11, 23);
        assert!(!d.reminder_enabled(mon));
        d.settings.default_reminders = true;
        assert!(d.reminder_enabled(mon));
        d.reminder_overrides.insert(mon.0, false);
        assert!(!d.reminder_enabled(mon));
    }

    #[test]
    fn carpool_matches_use_start_for_to_and_end_for_from() {
        let mut d = data();
        let mon = Day::from_ymd(2026, 11, 23);
        // Cat 960–1440, Ann 900–1380: no exact match either way.
        assert!(d.carpool_matches(mon, Dir::To).is_empty());
        d.others.entry(Person::of("ann")).or_default().insert(mon.0, DayPlan::Work { start: 960, end: 1200 });
        assert_eq!(d.carpool_matches(mon, Dir::To), vec![Person::of("ann")]);
        assert!(d.carpool_matches(mon, Dir::From).is_empty(), "to and from are independent");
        d.settings.carpool_window = 30;
        d.others.entry(Person::of("ben")).or_default().insert(mon.0, DayPlan::Work { start: 700, end: 1420 });
        assert_eq!(d.carpool_matches(mon, Dir::From), vec![Person::of("ben")]);
        assert!(d.carpool_matches(mon.plus(1), Dir::To).is_empty(), "I'm off Tuesday");
    }

    #[test]
    fn rides_and_summary() {
        let mut d = data();
        let mon = Day::from_ymd(2026, 11, 23);
        let mut c = Carpool { id: "c1".into(), from: "cat".into(), kind: "request".into(), day: mon.iso(), dir: "to".into(),
            to: vec!["ann".into(), "ben".into()], ..Default::default() };
        d.carpools.push(c.clone());
        assert!(d.has_active_carpool(mon, Dir::To));
        assert!(!d.has_active_carpool(mon, Dir::From));
        assert_eq!(d.ride_summary(mon, Dir::To), None);
        c.responses.insert("ann".into(), Answer { answer: "yes".into(), at: 1 });
        c.responses.insert("ben".into(), Answer { answer: "no".into(), at: 1 });
        d.carpools = vec![c.clone()];
        assert_eq!(d.ride_summary(mon, Dir::To).as_deref(), Some("Ann drives you"));
        c.kind = "offer".into();
        d.carpools = vec![c.clone()];
        assert_eq!(d.ride_summary(mon, Dir::To).as_deref(), Some("You drive Ann"));
        c.cancelled = 5;
        d.carpools = vec![c];
        assert_eq!(d.ride_summary(mon, Dir::To), None);
        assert!(!d.has_active_carpool(mon, Dir::To));
    }

    #[test]
    fn people_names_nicknames_and_serialisation() {
        let (ann, ben, _) = people();
        assert_eq!(ann.name(), "Ann");
        let users = vec![User { id: "ann".into(), name: "Ann".into(), ..Default::default() }];
        let nicks = BTreeMap::from([("ann".to_string(), "Annie".to_string())]);
        set_people(&users, &nicks);
        assert_eq!(ann.name(), "Annie");
        assert_eq!(ann.real_name(), "Ann");
        assert_eq!(Person::all(), vec![ann]);
        assert_eq!(Person::from_id("ben"), None, "no account any more");
        assert_eq!(serde_json::to_string(&ben).unwrap(), "\"ben\"");
        let back: Person = serde_json::from_str("\"ben\"").unwrap();
        assert_eq!(back, ben);
    }

    #[test]
    fn break_colours_only_move_forward() {
        let mut b = BreakState { start: 0, end: BreakState::LENGTH_MS, stage: 0 };
        assert_eq!(b.stage_at(0), 0);
        assert_eq!(b.stage_at(BreakState::LENGTH_MS - 4 * 60_000), 1);
        b.stage = b.stage_at(BreakState::LENGTH_MS - 30_000);
        assert_eq!(b.stage, 2);
        b.end += 10 * 60_000; // extended: plenty of time again, but stays red
        assert_eq!(b.stage_at(BreakState::LENGTH_MS - 30_000), 2);
    }

    #[test]
    fn minutes_worked_counts_only_the_part_inside_the_range() {
        let d = data();
        let mon = Day::from_ymd(2026, 11, 23);
        // Monday 16:00-24:00: from 20:00 that day to Tuesday noon = 4 h.
        assert_eq!(d.minutes_worked(mon.at(20 * 60), mon.plus(1).at(12 * 60)), 240);
        assert_eq!(d.minutes_worked(mon.at(0), mon.plus(7).at(0)), 480 + 510 + 480);
    }

    #[test]
    fn settings_tolerate_missing_fields() {
        let s: Settings = serde_json::from_str(r#"{"darkMode":false}"#).unwrap();
        assert!(!s.dark_mode);
        assert_eq!(s.commute_minutes, 30);
        let back: AppData = serde_json::from_str(&serde_json::to_string(&data()).unwrap()).unwrap();
        assert_eq!(back, data());
    }
}
