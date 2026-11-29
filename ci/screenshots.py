#!/usr/bin/env python3
"""End-to-end check + screenshots, run by CI.

Starts the real server (from the server repo) with the built web app, creates three accounts and
their weeks through the API, then drives the app like a person would: pick an account, sign in,
take a break, edit a day with the clock panel, carpool, inbox, pay, themes, and create a new
account from the app. iPhone layout in WebKit (Safari's engine) and desktop layout in Chromium.
Fails if the page throws an error or a change doesn't reach the server.
Usage: screenshots.py <dist-dir> <out-dir>
"""

import json
import os
import subprocess
import sys
import tempfile
import time
import urllib.error
import urllib.request
from datetime import date, datetime, timedelta
from zoneinfo import ZoneInfo

from playwright.sync_api import sync_playwright

DIST, OUT = sys.argv[1], sys.argv[2]
PORT = 8799
BASE = f"http://127.0.0.1:{PORT}"
TZ = "America/Chicago"
PW = "ci-pass"
os.makedirs(os.path.join(OUT, "logs"), exist_ok=True)
IDS = {}  # name -> account id


def api(method, path, body=None, token=None):
    headers = {"Content-Type": "application/json", "X-Device-Id": "ci-seed"}
    if token:
        headers["Authorization"] = "Bearer " + token
    data = json.dumps(body).encode() if body is not None else None
    with urllib.request.urlopen(urllib.request.Request(BASE + path, data=data, method=method, headers=headers), timeout=30) as r:
        return json.loads(r.read())


def login(name):
    return api("POST", "/api/auth/login", {"person": IDS[name], "password": PW, "deviceId": "ci-" + name})["token"]


def state(name):
    return api("GET", "/api/state?since=-1&wait=0", token=login(name))


def seed(today: date):
    monday = today - timedelta(days=today.weekday())
    w = lambda s, e: {"type": "work", "start": s, "end": e, "updated": 1}
    off = {"type": "off", "updated": 1}
    people = [
        ("Ann", "#FF3D3D", "#000000", {0: w(900, 1380), 2: w(1020, 1440), 4: off, "today": w(960, 1500)}),
        ("Ben", "#3D8BFF", "#3D8BFF", {0: w(960, 1440), 3: w(1080, 1560), "today": w(840, 1320)}),
        ("Cat", "#9C4DFF", "#FFFFFF", {0: w(960, 1440), 1: off, 2: w(1020, 1530), 3: w(960, 1440), 4: w(1080, 1560), 5: off, "today": w(960, 1470)}),
    ]
    for name, color, accent, days in people:
        r = api("POST", "/api/users/create", {"name": name, "color": color, "accent": accent, "password": PW})
        IDS[name] = r["id"]
        payload = {(today if k == "today" else monday + timedelta(days=k)).isoformat(): v for k, v in days.items()}
        api("POST", "/api/schedule", {"days": payload}, r["token"])
    # Earlier weeks, for the Pay tab.
    for i in (1, 2):
        mon = monday - timedelta(days=7 * i)
        api("POST", "/api/schedule", {"days": {(mon + timedelta(days=k)).isoformat(): w(960, 1440) for k in range(4)}}, login("Cat"))


def schedule_png(path, monday: date):
    """A clean printed-schedule image for the photo import."""
    from PIL import Image, ImageDraw, ImageFont
    try:
        font = ImageFont.truetype("DejaVuSans.ttf", 34)
    except OSError:
        font = ImageFont.load_default()
    img = Image.new("RGB", (1900, 420), "white")
    g = ImageDraw.Draw(img)
    xs = [40] + [330 + i * 220 for i in range(7)]
    rows = [["Name"] + [f"{(monday + timedelta(days=i)).month}/{(monday + timedelta(days=i)).day}" for i in range(7)],
            ["Smith, Joe", "OFF", "4p-12a", "OFF", "5p-1a", "4p-12a", "OFF", "OFF"],
            ["Doe, Cat", "4p-12a", "OFF", "5p-1a", "12p-8p", "OFF", "6p-2a", "OFF"]]
    for r, row in enumerate(rows):
        for x, text in zip(xs, row):
            g.text((x, 60 + r * 110), text, fill="black", font=font)
    img.save(path)


def main():
    data_dir = tempfile.mkdtemp()
    server = subprocess.Popen(
        [sys.executable, os.environ.get("SZ_SERVER_FILE", "server-repo/server/schedulezero_server.py"), "--port", str(PORT),
         "--data", data_dir, "--web", DIST, "--base", "/ScheduleZero"],
        stdout=open(os.path.join(OUT, "logs", "server.log"), "w"), stderr=subprocess.STDOUT,
    )
    try:
        for _ in range(50):
            try:
                api("GET", "/api/ping")
                break
            except Exception:
                time.sleep(0.2)
        # 5:05 PM: Cat is at work (4:00 PM - 12:30 AM), so the break button shows.
        now = datetime.now(ZoneInfo(TZ)).replace(hour=17, minute=5, second=0, microsecond=0)
        seed(now.date())
        errors = []
        with sync_playwright() as p:
            iphone = p.devices.get("iPhone 15") or p.devices["iPhone 13"]
            runs = [
                ("iphone", p.webkit, dict(iphone)),
                ("desktop", p.chromium, {"viewport": {"width": 1440, "height": 900}}),
            ]
            for name, engine, opts in runs:
                browser = engine.launch()
                ctx = browser.new_context(timezone_id=TZ, locale="en-US", color_scheme="dark", **opts)
                page = ctx.new_page()
                page.clock.set_fixed_time(now)
                log = open(os.path.join(OUT, "logs", f"console-{name}.txt"), "w")
                page.on("console", lambda m, log=log: log.write(f"[{m.type}] {m.text}\n"))
                page.on("pageerror", lambda e, name=name: errors.append(f"{name}: {e}"))
                run_flow(page, name, now)
                log.close()
                browser.close()
            # Ann (the main account) resets all data: wrong phrase first (case-sensitive).
            ann = login("Ann")
            try:
                api("POST", "/api/admin/reset", {"phrase": "iwanttodeletealldata"}, ann)
                raise SystemExit("reset accepted the wrong phrase")
            except urllib.error.HTTPError as e:
                if e.code != 400:
                    raise
            api("POST", "/api/admin/reset", {"phrase": "IWantToDeleteAllData"}, ann)
            if api("GET", "/api/users")["users"]:
                raise SystemExit("reset left accounts behind")
            print("reset all data ok")
            # Setup from the app (iPhone): the first account and the reset password.
            browser = p.webkit.launch()
            ctx = browser.new_context(timezone_id=TZ, locale="en-US", **dict(iphone))
            page = ctx.new_page()
            page.on("pageerror", lambda e: errors.append(f"create: {e}"))
            create_account_flow(page)
            browser.close()
        if errors:
            print("PAGE ERRORS:\n" + "\n".join(errors))
            sys.exit(1)
        print("screenshots ok")
    finally:
        server.terminate()


def shot(page, name):
    page.wait_for_timeout(450)
    page.screenshot(path=os.path.join(OUT, name + ".png"), full_page=False)
    print("saved", name)


def side(page, arg):
    page.click(f"[data-act=side][data-arg{'^' if arg.endswith(':') else ''}='{arg}']")
    page.wait_for_timeout(300)


def run_flow(page, n, now):
    page.goto(BASE + "/ScheduleZero/")
    page.wait_for_selector("[data-act=pick]", timeout=20000)
    shot(page, f"{n}-01-picker")
    page.click(f"[data-act=pick][data-arg={IDS['Cat']}]")
    page.wait_for_selector("#pw", timeout=15000)
    page.fill("#pw", "wrong-pass")
    page.click("[data-act=pw-submit]")
    page.wait_for_selector(".error", timeout=15000)
    page.fill("#pw", PW)
    page.click("[data-act=pw-submit]")
    page.wait_for_selector(".hero", timeout=15000)
    page.wait_for_timeout(1500)
    shot(page, f"{n}-02-home")

    # Break: the clock opens at the current time; starting it shows the green timer.
    page.click("[data-act=break-start]")
    page.wait_for_selector(".clock-sheet", timeout=5000)
    shot(page, f"{n}-03-break-clock")
    page.click("[data-act=clk-ok]")
    page.wait_for_selector(".break-card.green", timeout=5000)
    shot(page, f"{n}-04-break-timer")
    page.click("[data-act=break-end]")

    # Carpool: Ann starts at the same time today. Only one request per day and direction is
    # allowed, so cancel what an earlier run left open.
    cat = login("Cat")
    for c in api("GET", "/api/state?since=-1&wait=0", token=cat)["carpools"]:
        if c.get("from") == IDS["Cat"] and not c.get("cancelled"):
            api("POST", "/ScheduleZero/api/carpool", {"action": "cancel", "id": c["id"]}, cat)
    page.wait_for_timeout(1500)
    page.click(".hero [data-act=carpool]")
    page.wait_for_selector(".cp-dir.match", timeout=5000)
    page.click("[data-act=cp-compose][data-arg='to:request']")
    page.fill("#cp-note", "ci " + n)
    page.click("[data-act=cp-send]")
    page.wait_for_selector(".cp-card", timeout=10000)
    ann = login("Ann")
    st = api("GET", "/api/state?since=-1&wait=0", token=ann)
    mine = [m for m in st["inbox"] if m["title"] == "Cat asks for a ride to work" and ("ci " + n) in m["body"]]
    if not mine:
        raise SystemExit(f"{n}: Ann never got the carpool request: {st['inbox']}")
    api("POST", "/ScheduleZero/api/carpool", {"action": "respond", "id": mine[0]["carpool"], "answer": "yes"}, ann)
    page.wait_for_selector(".status.yes", timeout=40000)
    shot(page, f"{n}-05-carpool")
    page.keyboard.press("Escape")
    side(page, "inbox")
    page.wait_for_selector(".msg.unread", timeout=10000)
    page.click(".msg.unread [data-act=inbox-read]")
    page.wait_for_timeout(800)
    if any(m["read"] == 0 and m["title"] == "Ann will drive you to work" for m in state("Cat")["inbox"]):
        raise SystemExit(f"{n}: mark as read didn't reach the server")
    print(n, "carpool request, answer and mark-as-read synced")
    # Read messages can be dismissed for good.
    gone = page.locator(".msg:not(.unread) [data-act=inbox-dismiss]").first.get_attribute("data-arg")
    page.click(f".msg [data-act=inbox-dismiss][data-arg='{gone}']")
    page.wait_for_timeout(1200)
    if any(m["id"] == gone for m in state("Cat")["inbox"]):
        raise SystemExit(f"{n}: dismissed message is still in the inbox on the server")
    print(n, "inbox dismiss synced")

    # Clock in early: tap Start on today's card. The clock opens at the time now (5:05 PM).
    side(page, "home")
    page.click(".hero [data-act=clock-in]")
    page.wait_for_selector(".clock-sheet", timeout=5000)
    shot(page, f"{n}-06a-clock-in")
    page.click("[data-act=clk-ok]")
    page.wait_for_timeout(1500)
    today = now.date().isoformat()
    got = state("Cat")["people"][IDS["Cat"]].get(today, {}).get("start")
    if got != 17 * 60 + 5:
        raise SystemExit(f"{n}: clock-in time didn't reach the server: {got}")
    print(n, "clock in early synced")
    # Put today back for the next run (Cat starts at 4:00 PM like Ann).
    import time as _t
    api("POST", "/api/schedule", {"days": {today: {"type": "work", "start": 960, "end": 1470, "updated": int(_t.time() * 1000) + 5}}}, login("Cat"))

    # A break put in after its 30 minutes are over: no timer, just a note.
    page.wait_for_timeout(2500)
    page.click("[data-act=break-start]")
    page.wait_for_selector(".clock-sheet", timeout=5000)
    page.click("[data-act=clk-phase][data-arg=h]") if page.locator("[data-act=clk-phase]").count() else None
    page.click("[data-act=clk-h][data-arg='16']")
    page.wait_for_selector("[data-act=clk-m]", timeout=5000)
    page.click("[data-act=clk-m][data-arg='0']")
    page.click("[data-act=clk-ok]")
    page.wait_for_selector("[data-act=notice-close]", timeout=5000)
    if page.locator(".break-card").count():
        raise SystemExit(f"{n}: a break that already ended started a timer")
    page.click("[data-act=notice-close]")
    print(n, "late break recognised as over")

    # Day editor (from the Coming up cards) with the clock panel: a day becomes 5:30 PM - 12:00 AM.
    page.locator(".day-card").nth(1).click()
    page.wait_for_selector(".overlay", timeout=5000)
    page.click("[data-act=ed-mode][data-arg='0']")
    page.click("[data-act=ed-pick][data-arg=start]")
    page.wait_for_selector(".dial", timeout=5000)
    page.click("[data-act=clk-h][data-arg='17']")
    page.wait_for_selector("[data-act=clk-m]", timeout=5000)
    shot(page, f"{n}-06-clock-dial")
    page.click("[data-act=clk-m][data-arg='30']")
    page.click("[data-act=clk-style]")  # iOS wheels: same time
    page.wait_for_selector(".wheels", timeout=5000)
    page.wait_for_timeout(400)
    shot(page, f"{n}-07-clock-wheels")
    # Scrolling a wheel picks the row that stops in the band: five rows down is :35.
    page.evaluate("""() => { const w = document.querySelector('.wheel[data-wheel=clk-m]');
        w.scrollTop += w.querySelector('.wheel-item').getBoundingClientRect().height * 5; }""")
    page.wait_for_timeout(900)
    picked = page.locator(".wheel[data-wheel=clk-m] .wheel-item.on").first.inner_text()
    if picked != "35":
        raise SystemExit(f"{n}: scrolling the minutes wheel picked {picked!r}, not 35")
    print(n, "wheel scroll picks the minute")
    page.click("[data-act=clk-style]")  # back to the dial
    page.click("[data-act=clk-ok]")
    page.click("[data-act=ed-save]")
    page.wait_for_timeout(1000)
    starts = [d.get("start") for d in state("Cat")["people"][IDS["Cat"]].values()]
    if 1055 not in starts:
        raise SystemExit(f"{n}: edited shift (5:35 PM = 1055) never reached the server: {starts}")
    print(n, "clock edit synced")

    # Change of plans: out sick turns today into a day off; "going in after all" puts it back.
    side(page, "home")
    page.click(".hero [data-act=plans]")
    page.wait_for_selector(".plan-opt", timeout=5000)
    shot(page, f"{n}-07b-change-of-plans")
    page.click("[data-act=plans-off][data-arg=sick]")
    page.wait_for_timeout(1500)
    got = state("Cat")["people"][IDS["Cat"]].get(today, {})
    if got.get("type") != "off":
        raise SystemExit(f"{n}: out sick didn't make today a day off on the server: {got}")
    page.click("[data-act=notice-close]")
    page.click(".hero [data-act=plans]")
    page.click("[data-act=plans-undo]")
    page.wait_for_timeout(1500)
    got = state("Cat")["people"][IDS["Cat"]].get(today, {})
    if got.get("type") != "work" or got.get("start") != 960:
        raise SystemExit(f"{n}: going in after all didn't put the shift back: {got}")
    print(n, "change of plans (sick, then back) synced")

    # Pay: a comma works as the decimal point, and the rate follows the account.
    side(page, "pay")
    page.fill("#rate", "18,50")
    page.wait_for_timeout(2500)
    shot(page, f"{n}-08-pay")
    rate = state("Cat").get("prefs", {}).get("hourlyRate")
    if rate != 18.5:
        raise SystemExit(f"{n}: pay rate didn't reach the account: {rate}")
    print(n, "pay rate saved to the account")
    # A simple after-tax estimate from a rough tax share.
    page.fill("#tax", "20")
    page.wait_for_timeout(2000)
    tax = state("Cat").get("prefs", {}).get("taxRate")
    if tax != 20:
        raise SystemExit(f"{n}: tax share didn't reach the account: {tax}")
    if not page.locator("text=after 20% tax").count():
        raise SystemExit(f"{n}: no after-tax estimate on the Pay tab")
    print(n, "after-tax estimate shown")
    # Debts: Ann owes Cat $12.50 for gas; Ann sees the same debt.
    page.click("[data-act=debt-new]")
    page.select_option("select[data-change=debt-with]", IDS["Ann"])
    page.fill("[data-input=debt-amount]", "12,50")
    page.fill("[data-input=debt-note]", "gas " + n)
    page.click("[data-act=debt-save]")
    page.wait_for_timeout(1500)
    shot(page, f"{n}-08b-debts")
    ann_debts = state("Ann").get("debts", [])
    if not any(d["amount"] == 12.5 and d["note"] == "gas " + n and d["dir"] == "owed" for d in ann_debts):
        raise SystemExit(f"{n}: debt didn't reach the other person: {ann_debts}")
    print(n, "debt shared")

    # Settings: profile, nicknames, theme (White base, cyan, iOS style).
    side(page, "settings")
    shot(page, f"{n}-09-settings")
    # Only the server's main account (Ann, the first) can reset all data.
    if page.locator("[data-act=reset-go]:not([disabled])").count() or page.locator("[data-act=reset-show]:not([disabled])").count():
        raise SystemExit(f"{n}: reset all data is open to someone who isn't the main account")
    page.click("[data-act=theme-tab][data-arg=white]")
    page.click("[data-act=theme-accent][data-arg=cyan]")
    page.click("[data-act=theme-style][data-arg=ios]")
    page.wait_for_timeout(2500)
    shot(page, f"{n}-10-theme-white-ios")
    theme = state("Cat").get("prefs", {}).get("theme")
    if theme != "white:cyan:ios":
        raise SystemExit(f"{n}: theme didn't reach the account: {theme}")
    print(n, "theme saved to the account")
    # back to dark for the rest
    page.click("[data-act=theme-tab][data-arg=midnight]")
    page.click("[data-act=theme-accent][data-arg=purple]")
    page.click("[data-act=theme-style][data-arg=glass]")
    page.wait_for_timeout(600)
    side(page, "home")
    shot(page, f"{n}-11-home-glass")

    # Photo import (beta): soft check, Tesseract quality varies. The scan button sits on the
    # "next week" banner, so clear next week again (the clock test above put a day in it).
    if n == "iphone":
        try:
            mon = date.fromisoformat(now.date().isoformat()) - timedelta(days=now.weekday()) + timedelta(days=7)
            import time as _t
            stamp = int(_t.time() * 1000) + 10
            api("POST", "/api/schedule", {"days": {(mon + timedelta(days=k)).isoformat(): {"type": "none", "updated": stamp} for k in range(7)}}, login("Cat"))
            page.wait_for_selector("[data-act=ocr-open]", timeout=40000)
            monday = date.fromisoformat(now.date().isoformat()) - timedelta(days=now.weekday())
            png = os.path.join(OUT, "schedule.png")
            schedule_png(png, monday)
            page.click("[data-act=ocr-open]")
            page.fill("#ocr-name", "Doe, Cat")
            with page.expect_file_chooser() as fc:
                page.click("[data-act=ocr-pick]")
            fc.value.set_files(png)
            page.wait_for_selector(".ocr-row", timeout=60000)
            shot(page, f"{n}-12-ocr-review")
            print(n, "photo import read", page.locator(".ocr-row").count(), "days")
            page.click("[data-act=ocr-cancel]")
        except Exception as e:  # experimental: report, don't fail
            print(n, "photo import (beta) didn't finish:", e)
            shot(page, f"{n}-12-ocr-problem")


def create_account_flow(page):
    page.goto(BASE + "/ScheduleZero/")
    # An empty server opens straight to setup.
    page.wait_for_selector("#acct-reset", timeout=20000)
    if page.input_value("#acct-reset") != "IWantToDeleteAllData":
        raise SystemExit("setup doesn't default the reset password")
    page.fill("#acct-reset", "Delete Everything Now")
    page.fill("#acct-name", "Dee")
    page.click("[data-act=acct-swatch][data-arg='180:100']")  # cyan
    page.click("[data-act=acct-tab][data-arg='1']")
    page.click("[data-act=acct-acc-swatch][data-arg='0:0:0']")  # black accent
    shot(page, "create-01-form")
    page.click("[data-act=acct-tab][data-arg='0']")
    page.fill("#acct-pw", "dee-pass")
    page.fill("#acct-pw2", "dee-pass")
    page.click("[data-act=acct-save]")
    page.wait_for_selector(".hero", timeout=20000)
    shot(page, "create-02-home")
    users = api("GET", "/api/users")["users"]
    dee = [u for u in users if u["name"] == "Dee"]
    if not dee or dee[0]["color"] != "#00FFFF" or dee[0]["accent"] != "#000000" or not dee[0]["hasPassword"] or not dee[0].get("owner"):
        raise SystemExit(f"account from the app wasn't created right: {dee}")
    # The reset password viewer shows what was picked at setup.
    page.click("[data-act=side][data-arg=settings]")
    page.click("[data-act=reset-show]")
    page.wait_for_selector(".phrase", timeout=10000)
    if page.inner_text(".phrase").strip() != "Delete Everything Now":
        raise SystemExit("reset password viewer shows the wrong phrase")
    shot(page, "create-03-reset-phrase")
    print("setup from the app: main account and reset password")


if __name__ == "__main__":
    main()
