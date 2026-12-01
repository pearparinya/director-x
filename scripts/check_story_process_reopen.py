"""Verify real loopback POST persistence across Android process death."""
import json
import subprocess
import time
import threading
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

PACKAGE = "com.pearparinya.automovie"
PROJECT = "ci-process-reopen"
FOLDER = f"files/studio/{PROJECT}/gemini_job"
posts = []
raw_posts = []
lock = threading.Lock()

class Handler(BaseHTTPRequestHandler):
    def do_POST(self):
        raw_body = self.rfile.read(int(self.headers["Content-Length"]))
        body = json.loads(raw_body.decode("utf-8"))
        with lock:
            posts.append(body)
            raw_posts.append(raw_body)
        payload = json.dumps({"choices": [{"finish_reason": "stop", "message": {"content": '{"ok":true}'}}]}).encode()
        self.send_response(200)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(payload)))
        self.end_headers()
        self.wfile.write(payload)

def adb(*args):
    return subprocess.check_output(["adb", *args], text=True, timeout=40).strip()

def app(command):
    return adb("shell", "run-as", PACKAGE, "sh", "-c", "'" + command.replace("'", "'\\''") + "'")

def launch():
    adb("shell", "am", "start", "-W", "-n", PACKAGE + "/.StudioActivity")
    time.sleep(3)
    assert adb("shell", "pidof", PACKAGE), "App did not start"

def snapshot():
    return json.loads(app(f"cat {FOLDER}/status.json"))

def count():
    with lock:
        return len(posts)

server = ThreadingHTTPServer(("127.0.0.1", 0), Handler)
port = server.server_port
thread = threading.Thread(target=server.serve_forever, daemon=True)
thread.start()
try:
    adb("reverse", f"tcp:{port}", f"tcp:{port}")
    adb("shell", "am", "force-stop", PACKAGE)
    app(f"rm -rf files/studio/{PROJECT}; mkdir -p {FOLDER} shared_prefs")
    app(f"""echo '{{"provider":"groq","premise":"CI recovery fixture"}}' > {FOLDER}/spec.json""")
    app(f"""echo '<?xml version="1.0" encoding="utf-8" standalone="yes" ?><map><string name="project">{PROJECT}</string></map>' > shared_prefs/studio.xml""")
    adb("shell", "am", "start", "-W", "-n", PACKAGE + "/.RecoveryHttpProbeActivity", "--ei", "port", str(port))
    deadline = time.monotonic() + 30
    while time.monotonic() < deadline:
        try:
            before = snapshot()
        except (subprocess.CalledProcessError, ValueError):
            time.sleep(0.25)
            continue
        if before["state"] in ("paused", "failed"):
            break
        time.sleep(0.25)
    else:
        raise AssertionError("HTTP probe did not finish")
    assert before["state"] == "paused", before
    assert before["http_post_attempts"] == count() == 1, before
    assert posts[0]["messages"][0]["content"] == "recovery-probe"
    original_prompt_utf8 = posts[0]["messages"][0]["content"].encode("utf-8")
    original_request_utf8 = raw_posts[0]
    draft_key = "story_workflow_draft_true"
    draft = {"facts": "CI recovery fixture", "actors": ["ci-master"], "roles": {"ci-master": "lead"}, "props": {}, "confirmed_cast": True}
    import xml.etree.ElementTree as ET
    root = ET.Element("map")
    ET.SubElement(root, "string", name="project").text = PROJECT
    ET.SubElement(root, "string", name=draft_key).text = json.dumps(draft)
    xml = ET.tostring(root, encoding="unicode")
    adb("shell", "am", "force-stop", PACKAGE)
    import shlex
    app("printf %s " + shlex.quote(xml) + " > shared_prefs/studio.xml")
    launch()
    adb("shell", "am", "force-stop", PACKAGE)
    assert subprocess.run(["adb", "shell", "pidof", PACKAGE], capture_output=True).returncode != 0
    launch()
    time.sleep(5)
    restored = ET.fromstring(app("cat shared_prefs/studio.xml"))
    assert json.loads(restored.find(f"./string[@name='{draft_key}']").text) == draft, "Workflow draft changed after process death"
    after = snapshot()
    assert after["state"] == "paused", after
    assert after["http_post_attempts"] == count() == 1, after
    assert after["logical_requests"] == before["logical_requests"] == 1, after
    assert raw_posts == [original_request_utf8], "HTTP request bytes changed or a duplicate POST was sent"
    assert posts[0]["messages"][0]["content"].encode("utf-8") == original_prompt_utf8
    assert after == before, "Persisted status changed during process reopen"
    print("Process force-stop/relaunch: external HTTP POST count 1 -> 1; persisted paused state unchanged")
finally:
    try:
        adb("shell", "am", "force-stop", PACKAGE)
        app(f"rm -rf files/studio/{PROJECT}; rm -f shared_prefs/studio.xml")
        adb("reverse", "--remove", f"tcp:{port}")
    finally:
        server.shutdown()
        server.server_close()
        thread.join(timeout=5)
