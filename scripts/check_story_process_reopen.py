"""Run against the installed debug APK on a disposable CI emulator."""
import json
import subprocess
import time

PACKAGE = "com.pearparinya.automovie"
PROJECT = "ci-process-reopen"
FOLDER = f"files/studio/{PROJECT}/gemini_job"

def adb(*args):
    return subprocess.check_output(["adb", *args], text=True).strip()

def app(command):
    return adb("shell", "run-as", PACKAGE, "sh", "-c", "'" + command.replace("'", "'\\''") + "'")

def launch():
    adb("shell", "am", "start", "-W", "-n", PACKAGE + "/.StudioActivity")
    time.sleep(3)
    assert adb("shell", "pidof", PACKAGE), "App did not start"

status = {"state": "paused", "http_post_attempts": 3, "logical_requests": 2}
adb("shell", "am", "force-stop", PACKAGE)
try:
    app(f"mkdir -p {FOLDER}; mkdir -p shared_prefs")
    app(f"echo '{json.dumps(status)}' > {FOLDER}/status.json")
    app(f"""echo '{{"provider":"groq","premise":"CI recovery fixture"}}' > {FOLDER}/spec.json""")
    app(f"""echo '<?xml version="1.0" encoding="utf-8" standalone="yes" ?><map><string name="project">{PROJECT}</string></map>' > shared_prefs/studio.xml""")
    launch()
    adb("shell", "am", "force-stop", PACKAGE)
    assert subprocess.run(["adb", "shell", "pidof", PACKAGE], capture_output=True).returncode != 0, "Process survived force-stop"
    launch()
    actual = json.loads(app(f"cat {FOLDER}/status.json"))
    assert actual["http_post_attempts"] == 3, actual
    assert actual["logical_requests"] == 2, actual
    assert actual["state"] == "paused", actual
    print("Process force-stop/relaunch: persisted paused state and counters unchanged")
finally:
    adb("shell", "am", "force-stop", PACKAGE)
    app(f"rm -rf files/studio/{PROJECT}; rm -f shared_prefs/studio.xml")
