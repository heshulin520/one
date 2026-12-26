#!/usr/bin/env python3
"""Local Android 9 head-unit stand-in for the instrument assistant.

Why this exists: a real-car round trip costs minutes (get in, ignition, wait for
the cluster, screenshot, hand back). The emulator boots in ~15 s, installs in ~5 s
and screenshots in <1 s, so anything that is pure Java/UI can be iterated here
and only the cross-screen + OEM pieces go back to the car.

Image: system-images;android-28;google_apis;x86_64 (Android 9, API 28, x86_64),
AVD "car93" shaped like the head unit: 1920x1080 @ 320 dpi, 4 GB RAM, 8 cores.
Acceleration is WHPX, so guest time is close to host time.

Commands
  up                      boot the AVD and wait until the launcher is interactive
  down                    stop the emulator
  status                  one-line device / boot state
  install [apk]           install the debug APK (default build output)
  main                    open the scene assistant control page
  proj [--display N]      cold start the projection page (AUTO_DIRECT + AUTO_CONFIRM)
  shot [out]              screencap to PNG (default screenshots/emu-<stamp>.png)
  media                   print media sessions + notification listener state
  evidence                pull parked-evidence.xml
  log [pattern]           recent app logcat lines
"""

import argparse
import os
import re
import subprocess
import sys
import time

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SDK = os.path.join(ROOT, ".toolchain", "sdk")
ADB = os.path.join(SDK, "platform-tools", "adb.exe")
EMULATOR = os.path.join(SDK, "emulator", "emulator.exe")
AVD = "car93"
PKG = "dev.instrument.embracestudy"
APK = os.path.join(ROOT, "InstrumentAssistant", "embrace-study", "build",
                   "outputs", "apk", "debug", "embrace-study-debug.apk")
SERIAL = os.environ.get("EMU_SERIAL", "emulator-5554")

EXTRA = "dev.instrument.embracestudy.extra."


def set_serial(value):
    global SERIAL
    SERIAL = value


def run(args, timeout=180, check=False):
    proc = subprocess.run(args, capture_output=True, timeout=timeout)
    out = proc.stdout.decode("utf-8", "replace")
    err = proc.stderr.decode("utf-8", "replace")
    if check and proc.returncode != 0:
        raise SystemExit("failed: %s\n%s%s" % (" ".join(args), out, err))
    return out.strip(), err.strip(), proc.returncode


def adb(*args, timeout=180):
    return run([ADB, "-s", SERIAL] + list(args), timeout=timeout)


def shell(cmd, timeout=180):
    return adb("shell", cmd, timeout=timeout)


def online():
    out, _, _ = run([ADB, "devices"], timeout=30)
    for line in out.splitlines()[1:]:
        if line.startswith(SERIAL) and "device" in line:
            return True
    return False


def boot_completed():
    out, _, code = shell("getprop sys.boot_completed", timeout=30)
    return code == 0 and out.strip() == "1"


def cmd_up(args):
    if online() and boot_completed():
        print("already running: %s" % SERIAL)
        return 0
    busy = [p for p in run(["tasklist", "/FI", "IMAGENAME eq emulator.exe"])[0].splitlines()
            if "emulator.exe" in p.lower()]
    if not busy:
        env = dict(os.environ, ANDROID_SDK_ROOT=SDK, ANDROID_HOME=SDK)
        log = open(os.path.join(ROOT, "emu.log"), "ab")
        argv = [EMULATOR, "-avd", AVD, "-no-audio", "-no-boot-anim",
                "-gpu", args.gpu, "-memory", str(args.memory), "-cores", str(args.cores)]
        if not args.window:
            argv.append("-no-window")
        subprocess.Popen(argv, cwd=ROOT, env=env, stdout=log, stderr=log,
                         creationflags=0x00000008)  # DETACHED_PROCESS
        print("booting %s (%s, log: emu.log)" % (AVD, "windowed" if args.window else "headless"))
    deadline = time.time() + args.timeout
    while time.time() < deadline:
        if online() and boot_completed():
            print("ready after %.0fs" % (args.timeout - (deadline - time.time())))
            return 0
        time.sleep(2)
    print("timed out; see emu.log")
    return 1


def cmd_down(args):
    if online():
        adb("emu", "kill", timeout=30)
    print("stopped")
    return 0


def cmd_status(args):
    if not online():
        print("offline (%s not in `adb devices`)" % SERIAL)
        return 1
    props = shell("getprop ro.build.version.release; getprop ro.build.version.sdk; "
                  "getprop ro.product.cpu.abi; wm size; wm density")
    out = props[0].replace("\r", "").splitlines()
    version = shell("dumpsys package %s | grep versionName" % PKG)[0]
    print("android %s api %s %s | %s | %s" % (out[0], out[1], out[2], out[3], out[4]))
    print(("installed: " + version.split("=")[-1].strip()) if "versionName" in version
          else "app not installed")
    return 0


def cmd_install(args):
    apk = args.apk or APK
    if not os.path.exists(apk):
        print("missing apk: %s" % apk)
        return 1
    out, err, code = adb("install", "-r", "-d", apk, timeout=300)
    print(out or err)
    return 0 if "Success" in out else 1


def cmd_main(args):
    # CLEAR_TOP: the projection page is a separate activity in the same task, so a
    # plain start would only be delivered to the instance already on top.
    shell("am start -f 0x04000000 -n %s/.SceneAssistantActivity" % PKG)
    print("opened control page")
    return 0


def cmd_proj(args):
    # ParkedProjectionActivity is exported=false on purpose, so every entry goes
    # through the launcher activity exactly like on the car.
    shell("am force-stop %s" % PKG)
    time.sleep(1)
    extras = ["--ez", EXTRA + "AUTO_DIRECT", "true",
              "--ez", EXTRA + "AUTO_CONFIRM", "true"]
    if args.display is not None:
        extras += ["--ei", EXTRA + "TARGET_DISPLAY", str(args.display)]
    shell("am start -n %s/.SceneAssistantActivity %s" % (PKG, " ".join(extras)))
    time.sleep(args.wait)
    focus = shell("dumpsys window windows | grep mCurrentFocus")[0]
    present = shell("dumpsys window windows | grep -c Presentation")[0]
    print("focus: %s" % focus.strip())
    print("presentation windows: %s" % present.strip())
    return 0


def cmd_shot(args):
    out = args.out or os.path.join(ROOT, "screenshots",
                                   "emu-%s.png" % time.strftime("%H%M%S"))
    os.makedirs(os.path.dirname(out), exist_ok=True)
    display = args.display
    cmd = "screencap -p"
    if display is not None:
        cmd += " -d %d" % display
    with open(out, "wb") as handle:
        proc = subprocess.run([ADB, "-s", SERIAL, "exec-out", cmd],
                              stdout=handle, stderr=subprocess.DEVNULL, timeout=120)
    if proc.returncode != 0 or os.path.getsize(out) < 1000:
        print("screencap failed")
        return 1
    print(out)
    return 0


def cmd_media(args):
    sessions = shell("dumpsys media_session")[0]
    if "Media button" not in sessions and len(sessions) < 20:
        print("(empty media_session dump)")
    for line in sessions.splitlines()[:40]:
        if re.search(r"package=|state=PlaybackState|active=", line):
            print(line.strip())
    listeners = shell("settings get secure enabled_notification_listeners")[0]
    print("notification listeners: %s" % listeners.strip())
    return 0


def cmd_evidence(args):
    remote = "/data/local/tmp/ev-emu.xml"
    shell("run-as %s cat /data/data/%s/shared_prefs/parked-evidence.xml > %s"
          % (PKG, PKG, remote))
    local = os.path.join(ROOT, "ev-emu.xml")
    out, err, code = adb("pull", remote, local, timeout=120)
    if code != 0 or not os.path.exists(local):
        print("no evidence file yet (%s)" % (err or out))
        return 1
    print(local)
    return 0


def cmd_log(args):
    pattern = args.pattern or PKG
    out = shell("logcat -d -v brief | grep -iE '%s' | tail -40" % pattern, timeout=120)
    print(out[0] or "(no matching lines)")
    return 0


def main(argv):
    parser = argparse.ArgumentParser(description="local Android 9 stand-in for car testing")
    parser.add_argument("--serial", default=SERIAL)
    subs = parser.add_subparsers(dest="cmd", required=True)

    up = subs.add_parser("up")
    up.add_argument("--timeout", type=int, default=240)
    up.add_argument("--memory", type=int, default=4096)
    up.add_argument("--cores", type=int, default=8)
    up.add_argument("--window", action="store_true", help="show the emulator window")
    up.add_argument("--gpu", default="swiftshader_indirect",
                    help="host GPU mode; use 'host' for a smooth window")
    up.set_defaults(func=cmd_up)

    subs.add_parser("down").set_defaults(func=cmd_down)
    subs.add_parser("status").set_defaults(func=cmd_status)

    inst = subs.add_parser("install")
    inst.add_argument("apk", nargs="?")
    inst.set_defaults(func=cmd_install)

    subs.add_parser("main").set_defaults(func=cmd_main)

    proj = subs.add_parser("proj")
    proj.add_argument("--display", type=int, default=None)
    proj.add_argument("--wait", type=float, default=3.0)
    proj.set_defaults(func=cmd_proj)

    shot = subs.add_parser("shot")
    shot.add_argument("out", nargs="?")
    shot.add_argument("--display", type=int, default=None)
    shot.set_defaults(func=cmd_shot)

    subs.add_parser("media").set_defaults(func=cmd_media)
    subs.add_parser("evidence").set_defaults(func=cmd_evidence)

    log = subs.add_parser("log")
    log.add_argument("pattern", nargs="?")
    log.set_defaults(func=cmd_log)

    args = parser.parse_args(argv)
    set_serial(args.serial)
    return args.func(args)


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
