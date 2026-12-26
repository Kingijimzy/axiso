import pathlib

p = pathlib.Path('app/src/main/java/dev/peanuts/app/MainActivity.java')
s = p.read_text(encoding='utf-8')
orig = s


def rep(old, new):
    global s
    if new in s:
        return False
    assert s.count(old) == 1, 'not found exactly once: ' + old[:60]
    s = s.replace(old, new)
    return True


rep('        new AlertDialog.Builder(this).setTitle("Questions and answers").setMessage(text)',
    '        new dev.peanuts.ui.Sheet(this).setTitle("Questions and answers").setMessage(text)')

rep('        Ui.add(about, t, 10);\n        refreshSettings();',
    '        Ui.add(about, t, 10);\n'
    '        Ui.add(about, Ui.small(this, AxisoEngine.summary()), 10);   // the engines of this build and their state (Axiso 2.0, AxisoEngine)\n'
    '        refreshSettings();')

rep('    private void startWithDriver(Game g, ProgramSwitchActivity.Handoff switched) {\n        Game.touch(this, g);',
    '    private void startWithDriver(Game g, ProgramSwitchActivity.Handoff switched) {\n'
    '        dev.peanuts.axiso.EngineRouter.Route route = AxisoEngine.route(g, true);   // every start goes through the engine registry (Axiso 2.0, EngineRouter)\n'
    '        if (!route.canRun()) { error(route.text()); return; }\n'
    '        Game.touch(this, g);')

if s == orig:
    print('already patched')
else:
    p.write_text(s, encoding='utf-8')
    print('patched')
