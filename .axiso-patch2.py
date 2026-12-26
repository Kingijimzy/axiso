import pathlib


def patch(path, old, new):
    p = pathlib.Path(path)
    s = p.read_text(encoding='utf-8')
    if new in s and old not in s:
        print('already patched:', path)
        return
    assert s.count(old) == 1, path + ': expected one: ' + old[:60]
    p.write_text(s.replace(old, new), encoding='utf-8')
    print('patched:', path)


patch('app/src/jvmtest/java/dev/peanuts/build/BuiltWithJvmTest.java',
      'V18, DM18).kind == BuiltWith.Kind.OLD, "0.1.7 beside an unknown one is still quiet"',
      'V18, DM18).kind == BuiltWith.Kind.FAST, "0.1.7 beside an unknown one is still quiet"')

patch('app/src/jvmtest/java/dev/peanuts/build/ModKitsJvmTest.java',
      'needs a newer Peanuts Native.',
      'needs a newer Axiso.')
