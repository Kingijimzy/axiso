"""Axiso 2.0's look and words are the app's own: the Axiso theme is the default, the new screens use the app's one dialog
and building blocks (Sheet, Ui.explain, Ui.confirmDanger), no other product's name is in their words, the About count is
Axiso points, and the files they share go through Axiso's read-only share provider.

Source checks only: no Android SDK here. The look itself is seen on a phone."""
import re
import unittest
from pathlib import Path

REPO = Path(__file__).resolve().parents[1]
APP = REPO / 'app/src/main'
JAVA = APP / 'java/dev/peanuts'
UI = JAVA / 'ui'
NX = JAVA / 'app'

AXISO_SCREENS = ['PortUi.java', 'BenchmarkUi.java', 'CompatibilityUi.java', 'GameDoctorUi.java', 'SaveManagerUi.java',
                 'CompanionManagerUi.java', 'AxisoShare.java', 'AxisoShareProvider.java', 'AxisoIdentities.java']
STRING = re.compile(r'"((?:[^"\\]|\\.)*)"')
OTHER = ('peanut', 'banana', 'winlator', 'yuzu', 'orion', 'ryujinx', 'skyline')


def read(p):
    return Path(p).read_text(encoding='utf-8')


class Look(unittest.TestCase):
    def test_axiso_theme_is_the_default(self):
        prefs = read(JAVA / 'PeanutsPrefs.java')
        self.assertIn('public static String theme(Context c) { return of(c).getString("theme", "axiso"); }', prefs,
                      'a fresh install starts in the Axiso look: the violet lattice under two axes of light')

    def test_new_screens_use_the_app_blocks(self):
        sheet = read(UI / 'Sheet.java')
        self.assertIn('public class Sheet extends AlertDialog.Builder', sheet)
        for name in AXISO_SCREENS:
            s = read(NX / name)
            self.assertNotIn('AlertDialog.Builder(', s, f'{name}: a dialog goes through Sheet (Ui.explain, Ui.confirmDanger, Sheet)')
            self.assertNotIn('import androidx', s, f'{name}: the app has no AndroidX')
            self.assertNotIn('import org.json', s, f'{name}: the Axiso 2.0 screens sit on the pure-Java package')

    def test_no_other_products_name_in_the_new_screens(self):
        for name in AXISO_SCREENS:
            s = read(NX / name)
            for lit in STRING.findall(s):
                if lit == 'peanuts':
                    continue   # the companion folder name the runtime reads (CompanionSection.root), not a brand word
                low = lit.lower()
                for bad in OTHER:
                    self.assertNotIn(bad, low, f'{name}: another product\'s name in a string: {lit!r}')

    def test_core_screens_use_the_axiso_core(self):
        for name in ('BenchmarkUi.java', 'CompatibilityUi.java', 'CompanionManagerUi.java'):
            s = read(NX / name)
            self.assertRegex(s, r'import dev\.peanuts\.axiso\.', name + ': the screen sits on the Axiso 2.0 core')

    def test_axiso_points_is_the_apps_own_word(self):
        for rel in ('ui/AboutPage.java', 'ui/SettingsPage.java', 'ui/SettingsSections.java', 'app/MainActivity.java'):
            s = read(JAVA / rel)
            self.assertNotIn('Peanuts cracked', s, rel + ': the About count uses the app\'s own name')
            self.assertNotIn('peanuts cracked', s, rel)
        self.assertIn('"Axiso points"', read(JAVA / 'ui/AboutPage.java'))
        self.assertIn('Axiso points', read(JAVA / 'ui/SettingsSections.java'))

    def test_the_share_provider_only_serves_the_share_folder(self):
        manifest = read(APP / 'AndroidManifest.xml')
        self.assertIn('android:name="dev.peanuts.app.AxisoShareProvider"', manifest)
        self.assertIn('android:authorities="${applicationId}.axisoshare"', manifest)
        prov = read(NX / 'AxisoShareProvider.java')
        self.assertIn('AxisoShare.dir(getContext())', prov)
        self.assertIn('AxisoShare.validName(n)', prov)
        self.assertIn('if (!"r".equals(mode)) throw new SecurityException', prov, 'read-only')
        share = read(NX / 'AxisoShare.java')
        self.assertIn('if (n == null || n.isEmpty() || n.length() > 96 || n.startsWith(".")) return false;', share)
        self.assertIn('Intent.FLAG_GRANT_READ_URI_PERMISSION', share)
        # the two share writers go through AxisoShare, never a file:// link
        for name in ('CompatibilityUi.java', 'PortUi.java'):
            s = read(NX / name)
            self.assertIn('AxisoShare.dir(a)', s, name + ': share files are written into the share folder')
            self.assertIn('AxisoShare.send(a, ', s, name + ': the share sheet comes from AxisoShare')
            self.assertNotIn('file://', s, name)

    def test_benchmark_plan_and_input_test_are_honest(self):
        bench = read(NX / 'BenchmarkUi.java')
        self.assertIn('BenchmarkPlan.build(', bench, 'the loop comes from the pure-Java plan')
        self.assertIn('restore(a);', bench, 'the player\'s settings go back after each run')
        self.assertIn('cancelPlan(a)', bench, 'a waiting plan can be stopped')
        ga = read(NX / 'GameActivity.java')
        self.assertIn('benchMeasured()', ga, 'the measurement ends in the input test prompt')
        self.assertIn('benchInputPassed = true; finishBenchmark();', ga, 'only a tap marks the input test as passed')
        self.assertIn('System.currentTimeMillis(), benchInputPassed);', ga, 'the result carries the input test')
        self.assertIn('ui.postDelayed(() -> { if (!benchDone) finishBenchmark(); }, 20000);', ga, 'no tap in 20 s: no input test')
        comm = read(NX / 'CompatibilityUi.java')
        self.assertIn('CompatibilityExchange.importFile(tmp.toPath(), book)', comm)
        self.assertIn('CompatibilityExchange.forSharing(load(a), key)', comm)
        ex = read(JAVA / 'axiso/CompatibilityExchange.java')
        self.assertIn('r.hasEvidence() ? Confidence.COMMUNITY_TESTED : Confidence.EXPERIMENTAL', ex,
                      'a file never makes a VERIFIED record here')
        self.assertNotIn('Confidence.VERIFIED;', ex)

    def test_workshop_and_companion_manager_are_wired(self):
        port = read(NX / 'PortUi.java')
        self.assertIn('PortWorkshop.restore(root, zip)', port)
        self.assertIn('PortWorkshop.pack(dir, recipe, zip)', port)
        self.assertIn('PortWorkshop.scan(dir, pkg, label, version, code, System.currentTimeMillis())', port)
        comp = read(NX / 'CompanionManagerUi.java')
        self.assertIn('CompanionLedger.scan(roots)', comp)
        self.assertIn('CompanionPort.repair(e.root, e.folder, a)', comp)
        self.assertIn('CompanionPort.remove(e.root, e.folder, a)', comp)
        main = read(NX / 'MainActivity.java')
        self.assertIn('CompanionManagerUi.open(this)', main, 'Settings › Help has the row')
        self.assertIn('AxisoIdentities.sync(this);', main, 'the library identities follow the library on every resume')


if __name__ == '__main__':
    unittest.main()
