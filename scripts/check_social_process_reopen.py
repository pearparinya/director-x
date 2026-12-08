"""Debug Android process-death acceptance for production social final journal and save."""
import json
import subprocess
import time

PACKAGE = "com.pearparinya.automovie"
ROOT = "files/ci-social-reopen"

def adb(*args):
    return subprocess.check_output(["adb", *args], text=True, timeout=40).strip()

def app(*args):
    return adb("shell", "run-as", PACKAGE, *args)

def stop():
    adb("shell", "am", "force-stop", PACKAGE)
    assert subprocess.run(["adb", "shell", "pidof", PACKAGE], capture_output=True).returncode != 0

def phase(name):
    app("rm", "-f", ROOT+"/result.json")
    adb("shell", "am", "start", "-W", "-n", PACKAGE+"/.SocialRecoveryProbeActivity", "--es", "phase", name)
    deadline = time.monotonic()+30
    while time.monotonic()<deadline:
        try:
            row=json.loads(app("cat", ROOT+"/result.json"))
        except (subprocess.CalledProcessError, ValueError):
            time.sleep(.25)
            continue
        assert row["ok"], row
        assert row["phase"]==name, row
        assert adb("shell","pidof",PACKAGE)
        return row
    raise AssertionError("fixture timed out: "+name)

try:
    stop()
    app("rm","-rf",ROOT)
    before=phase("prepare")
    assert before["state"]=="FINAL_RESULT_READY" and before["posts"]==0
    stop()
    saved=phase("save")
    assert saved["state"]=="FINAL_RESULT_READY" and saved["posts"]==1
    filename=ROOT+"/history/"+saved["postId"]+".json"
    original=app("cat",filename)
    stop()
    final=phase("complete")
    assert final["state"]=="COMPLETED" and final["posts"]==1
    for field in ("jobId","postId","fingerprint"):
        assert before[field]==saved[field]==final[field], field
    assert original==app("cat",filename)
    print(json.dumps({"test":"social-final-save-process-death","result":"PASS","phases":[before,saved,final]},ensure_ascii=False))
    stop()
    app("rm","-rf",ROOT)
    writer=phase("writer")
    assert writer["state"]=="WRITER_COMPLETED" and writer["posts"]==0
    stop()
    reviewer=phase("reviewer")
    assert reviewer["state"]=="REVIEWER_COMPLETED" and reviewer["posts"]==0
    stop()
    resumed=phase("reviewer-resume")
    assert resumed["state"]=="REVIEWER_COMPLETED" and resumed["posts"]==0
    for field in ("jobId","postId","writerHash"):
        assert writer[field]==reviewer[field]==resumed[field], field
    assert reviewer["reviewHash"] and reviewer["reviewHash"]==resumed["reviewHash"]
    print(json.dumps({"test":"social-writer-reviewer-checkpoint-process-death","result":"PASS","phases":[writer,reviewer,resumed]},ensure_ascii=False))
finally:
    stop()
    app("rm","-rf",ROOT)
