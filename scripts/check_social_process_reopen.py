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
    # Restore the exact persisted post through the real production StudioActivity,
    # not the debug journal probe. All data here belongs to the disposable emulator.
    stop()
    import base64
    import uuid
    import xml.etree.ElementTree as ET
    post=json.loads(original)
    post_id=str(uuid.uuid4())
    post["id"]=post_id
    post["createdAt"]=int(time.time()*1000)
    post["savedCaption"]="ทดสอบเรียกคืนแคปชั่นเดิม #ข้อคิด #นายเปียบ้านคลองขุด"
    payload=base64.b64encode(json.dumps(post,ensure_ascii=False).encode()).decode()
    # Use a unique fixture file and preserve the previous preference contents.
    history="files/social_posts"
    fixture=history+"/"+post_id+".json"
    prefs="shared_prefs/studio.xml"
    app("mkdir","-p",history)
    def write_file(path, encoded):
        assert subprocess.run(["adb","shell",f"run-as {PACKAGE} sh -c 'echo {encoded} | base64 -d > {path}'"],timeout=40).returncode==0
    try:
        previous_prefs=app("cat",prefs)
    except subprocess.CalledProcessError:
        previous_prefs=None
    try:
        write_file(fixture,payload)
        root=ET.fromstring(previous_prefs) if previous_prefs else ET.Element("map")
        for element in list(root):
            if element.get("name")=="social_handoff_post":
                root.remove(element)
        ET.SubElement(root,"string",name="social_handoff_post").text=post_id
        app("mkdir","-p","shared_prefs")
        write_file(prefs,base64.b64encode(ET.tostring(root,encoding="utf-8")).decode())
        # Confirm a process is absent immediately before launching production UI.
        stop()
        adb("shell","am","start","-W","-n",PACKAGE+"/.StudioActivity")
        deadline=time.monotonic()+35
        matched=False
        while time.monotonic()<deadline:
            adb("shell","uiautomator","dump","/sdcard/social-recovery-window.xml")
            window=ET.fromstring(adb("shell","cat","/sdcard/social-recovery-window.xml"))
            texts=[node.get("text","") for node in window.iter("node")]
            if post["quote"] in texts and "ภาพโพสต์และแคปชั่น" in texts:
                matched=True
                break
            time.sleep(.5)
        assert matched,"Production UI did not reopen persisted post after force-stop"
        assert adb("shell","pidof",PACKAGE)
        assert json.loads(app("cat",fixture))==post
        print(json.dumps({"test":"social-handoff-production-process-death","result":"PASS","postId":post_id},ensure_ascii=False))
    finally:
        stop()
        app("rm","-f",fixture)
        if previous_prefs is None:
            app("rm","-f",prefs)
        else:
            write_file(prefs,base64.b64encode(previous_prefs.encode()).decode())

finally:
    stop()
    app("rm","-rf",ROOT)
