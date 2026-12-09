#!/usr/bin/env python3
"""Port one of Mallard's plugin tests (lms-plugin/test/*.t) onto this repository's layout.

Usage:  python3 tools/port/mallard-test.py <mallard test.t> <out.t>

Mallard's tests print their own [PASS]/[FAIL] lines; here they run under Test::More (prove), with the shared Lyrion
stand-ins in test/perl/lib and the plugin's modules through test/perl/inc. The cases themselves are kept as they are.
"""

import re
import sys

src, out = sys.argv[1], sys.argv[2]
t = open(src, encoding="utf-8").read()

# Mallard's @INC hook (its modules read from ../MallardHelper): they come through test/perl/inc here.
t = re.sub(r"[ \t]*unshift @INC, sub \{[^\n]*?MallardHelper[^\n]*?return \$fh \};?[ \t]*\n?", "", t)
t = t.replace("Plugins::MallardHelper::", "Plugins::MaterialSkin::Away::").replace("Plugins/MallardHelper/", "Plugins/MaterialSkin/Away/")
t = re.sub(r"BEGIN \{\s*\}\n", "", t)
# Its harness: Test::More's, its ok(label, cond) kept.
t = t.replace("my ($pass, $fail) = (0, 0);\n", "")
t = re.sub(r"sub ok \{ my \(\$label, \$cond\) = @_; .*\n",
           "use lib \"$FindBin::Bin/lib\", \"$FindBin::Bin/inc\";\nuse Test::More ();\nsub ok { my ($label, $cond) = @_; Test::More::ok($cond, $label) }\n", t, count=1)
t = re.sub(r'\nprint "\\n\$pass/" \. \(\$pass \+ \$fail\) \. ".*?\\n";\nexit\(\$fail \? 1 : 0\);\n', "\nTest::More::done_testing();\n", t)
# Where a test reads a module's source, it is this repository's.
t = t.replace('"$FindBin::Bin/../MallardHelper/', '"$FindBin::Bin/../../MaterialSkin/Away/')
t = "#!/usr/bin/perl\n# Ported from Mallard (meltface-80/MusicD-LMS-Remote lms-plugin/test) by tools/port/mallard-test.py.\n" + t.split("\n", 1)[1]
open(out, "w", encoding="utf-8").write(t)
