"""Axiso 2.0 core (dev.peanuts.axiso): unified game identity, execution adapters, device advice, compatibility book,
Port Doctor and Save Guardian.

The pure half runs on the JVM (app/src/jvmtest/java/dev/peanuts/axiso/AxisoCoreJvmTest.java), skipped without a JDK, as
test_build_queue.py does. The source checks keep the package free of Android classes, game IDs and JSON.
"""
import re
import shutil
import subprocess
import tempfile
import unittest
from pathlib import Path

REPO = Path(__file__).resolve().parents[1]
SRC_DIR = REPO / 'app/src/main/java/dev/peanuts/axiso'
TEST = REPO / 'app/src/jvmtest/java/dev/peanuts/axiso/AxisoCoreJvmTest.java'
ROUTER_TEST = REPO / 'app/src/jvmtest/java/dev/peanuts/axiso/EngineRouterJvmTest.java'
PERF_TEST = REPO / 'app/src/jvmtest/java/dev/peanuts/axiso/PerfLabJvmTest.java'
PORT_TEST = REPO / 'app/src/jvmtest/java/dev/peanuts/axiso/PortProbeJvmTest.java'
AXISO2_TEST = REPO / 'app/src/jvmtest/java/dev/peanuts/axiso/Axiso2JvmTest.java'
AXISO3_TEST = REPO / 'app/src/jvmtest/java/dev/peanuts/axiso/Axiso3JvmTest.java'
PC_TEST = REPO / 'app/src/jvmtest/java/dev/peanuts/axiso/PcImportJvmTest.java'


def read(p):
    return Path(p).read_text(encoding='utf-8')


@unittest.skipUnless(shutil.which('javac') and shutil.which('java'), 'no JDK')
class AxisoCoreJvm(unittest.TestCase):
    def test_core(self):
        srcs = sorted(SRC_DIR.glob('*.java'))
        self.assertTrue(srcs, 'no Axiso core sources')
        with tempfile.TemporaryDirectory() as d:
            c = subprocess.run(['javac', '-Xlint:all,-serial', '-Werror', '-encoding', 'UTF-8', '-d', d]
                               + [str(s) for s in srcs] + [str(TEST), str(ROUTER_TEST), str(PERF_TEST), str(PORT_TEST), str(AXISO2_TEST), str(AXISO3_TEST), str(PC_TEST)], capture_output=True, text=True)
            self.assertEqual(c.returncode, 0, c.stderr)
            for main in ('dev.peanuts.axiso.AxisoCoreJvmTest', 'dev.peanuts.axiso.EngineRouterJvmTest', 'dev.peanuts.axiso.PerfLabJvmTest',
                         'dev.peanuts.axiso.PortProbeJvmTest', 'dev.peanuts.axiso.Axiso2JvmTest', 'dev.peanuts.axiso.Axiso3JvmTest',
                         'dev.peanuts.axiso.PcImportJvmTest'):
                r = subprocess.run(['java', '-cp', d, main], capture_output=True, text=True, timeout=300)
                self.assertEqual(r.returncode, 0, r.stderr)
                self.assertEqual(r.stdout.strip(), 'ok', main + ': ' + r.stdout + r.stderr)


class Rules(unittest.TestCase):
    def test_no_android_or_json(self):
        for p in sorted(SRC_DIR.glob('*.java')):
            src = read(p)
            self.assertNotIn('import android', src, p.name)
            self.assertNotIn('import org.json', src, p.name)

    def test_no_game_title_ids(self):
        # Shared code never names a game (AGENTS.md, Architecture P5): no 16-figure hex title ID in the package
        for p in sorted(SRC_DIR.glob('*.java')):
            bad = re.findall(r'\b[0-9A-Fa-f]{16}\b', read(p))
            self.assertEqual(bad, [], p.name)

    def test_adapter_states_are_honest(self):
        # Only the Switch engine is READY today; the port importer and PC engines are not in this build
        src = read(SRC_DIR / 'ExecutionAdapters.java')
        self.assertIn('Platform.SWITCH_NATIVE, ExecutionAdapter.State.READY', src)
        self.assertIn('Platform.ANDROID_PORT, ExecutionAdapter.State.NOT_BUILT', src)
        self.assertIn('Platform.PC_COMPAT, ExecutionAdapter.State.UNAVAILABLE', src)
        self.assertIn('Platform.PC_RECOMPILED, ExecutionAdapter.State.NOT_BUILT', src)

    def test_verified_needs_evidence(self):
        src = read(SRC_DIR / 'CompatibilityBook.java')
        self.assertIn('r.status == Confidence.VERIFIED && !r.hasEvidence()', src)
        self.assertIn('throw new IllegalArgumentException', src)


if __name__ == '__main__':
    unittest.main()
