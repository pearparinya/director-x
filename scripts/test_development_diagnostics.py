import unittest
from development_diagnostics import GATES, diagnose, gates

class DiagnosticsTest(unittest.TestCase):
    def test_failure_classification(self):
        self.assertEqual(diagnose("Received status code 429")[0]["category"], "dependency_throttle")
        self.assertEqual(diagnose("Activity never becomes requested state")[0]["category"], "activity_lifecycle")
        self.assertEqual(diagnose("AssertionError")[0]["category"], "assertion_failure")

    def test_exact_head_and_latest_failure(self):
        head = "a" * 40
        runs = [dict(name=n, head_sha=head, status="completed", conclusion="success", run_number=1) for n in GATES]
        self.assertTrue(gates(head, runs)["ci_pass"])
        self.assertFalse(gates("b" * 40, runs)["ci_pass"])
        self.assertFalse(gates(head, runs[:-1])["ci_pass"])
        runs.append(dict(runs[0], run_number=2, conclusion="failure"))
        self.assertFalse(gates(head, runs)["ci_pass"])

if __name__ == "__main__":
    unittest.main()
