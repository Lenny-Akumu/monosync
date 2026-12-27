"""Centre of the first element whose text or description matches."""
import re, sys
import xml.etree.ElementTree as ET

for n in ET.parse(sys.argv[1]).iter("node"):
    if any(re.search(sys.argv[2], n.get(k) or "") for k in ("text", "content-desc")):
        a, b, c, d = map(int, re.findall(r"\d+", n.get("bounds")))
        print((a + c) // 2, (b + d) // 2)
        sys.exit()
sys.exit("not on screen: " + sys.argv[2])
