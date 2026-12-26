"""Where to touch: the middle of what says this, in a uiautomator dump."""
import re, sys
import xml.etree.ElementTree as T
for n in T.parse(sys.argv[1]).iter('node'):
    if sys.argv[2].lower() in (n.get('text', '').lower(), n.get('content-desc', '').lower()):
        a, b, c, d = map(int, re.findall(r'\d+', n.get('bounds'))); print((a + c) // 2, (b + d) // 2); break
