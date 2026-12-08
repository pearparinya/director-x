import unittest
from development_diagnostics import GATES, diagnose, gates

class DiagnosticsTest(unittest.TestCase):
    def test_failure_classification(self):
        self.assertEqual(diagnose("Received status code 429")[0]["category"], "dependency_throttle")
        self.assertEqual(diagnose("Activity never becomes requested state")[0]["category"], "activity_lifecycle")
        self.assertEqual(diagnose("AssertionError")[0]["category"], "assertion_failure")

    def test_required_gate_contract(self):
        self.assertEqual(len(GATES), 9)
        self.assertIn("Smart Workflow Functional Acceptance", GATES)
        self.assertIn("DIRECTOR X Development Control Center", GATES)

    def test_exact_head_and_latest_failure(self):
        head = "a" * 40
        runs = [dict(name=n, head_sha=head, event="pull_request", status="completed", conclusion="success", run_number=1) for n in GATES]
        self.assertTrue(gates(head, runs)["ci_pass"])
        self.assertFalse(gates("b" * 40, runs)["ci_pass"])
        self.assertFalse(gates(head, runs[:-1])["ci_pass"])
        self.assertFalse(gates(head, [dict(r, event="push") for r in runs])["ci_pass"])
        self.assertFalse(gates(head, [dict(r, status="in_progress", conclusion="success") for r in runs])["ci_pass"])
        runs.append(dict(runs[0], run_number=2, conclusion="failure"))
        self.assertFalse(gates(head, runs)["ci_pass"])

class ProfilerTest(unittest.TestCase):
    def test_real_process_exit_and_measurement(self):
        import sys
        import json
        import tempfile
        from pathlib import Path
        from development_profiler import profile
        with tempfile.TemporaryDirectory() as directory:
            output = Path(directory) / "profile.json"
            for expected in (0, 7):
                self.assertEqual(profile([sys.executable, "-c", "import sys; sys.exit(" + str(expected) + ")"], output), expected)
                report = json.loads(output.read_text())
                self.assertEqual(report["exit_code"], expected)
                self.assertGreater(report["elapsed_ms"], 0)
                self.assertGreater(report["child_peak_rss_kib_linux"], 0)

if __name__ == "__main__":
    unittest.main()
