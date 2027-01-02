"""Regression checks against the exact production dashboard SQL."""
from pathlib import Path
import re, sqlite3
src=Path("app/src/main/java/com/mike/ring/RingStore.java").read_text()
db=sqlite3.connect(":memory:")
for statement in re.findall(r'd\.execSQL\("(CREATE TABLE (?:sessions|samples)\(.*?)"\)',src):
    db.execute(statement)
completed=re.search(r'rawQuery\("(SELECT \* FROM sessions WHERE active=0 AND end>=\? AND end<\? ORDER BY end DESC,start DESC)"',src)[1]
summary=re.search(r'rawQuery\("(SELECT COUNT\(\*\),AVG\(bpm\),MAX\(bpm\) FROM samples WHERE session=\?)"',src)[1]
def add(s,e,active,ms):
    db.execute("INSERT INTO sessions(start,end,kind,mode,detail,active,active_ms) VALUES(?,?,?,?,?,?,?)",(s,e,"BodyCombat","Practice","",active,ms))
add(10,20,0,10)
add(90,110,0,20) # crosses midnight
add(150,170,0,20) # completed without samples
add(180,190,1,10) # still active
add(199,200,0,1) # completes tomorrow
db.executemany("INSERT INTO samples(session,ts,bpm) VALUES(?,?,?)",[(90,102,80),(90,108,120)])
assert [row[0] for row in db.execute(completed,(100,200))]==[150,90]
assert sum(row[7] for row in db.execute(completed,(100,200)))==40
assert db.execute(summary,(90,)).fetchone()==(2,100.0,120)
assert db.execute(summary,(150,)).fetchone()==(0,None,None)
db.execute("UPDATE sessions SET active=0,end=195 WHERE start=180")
assert [row[0] for row in db.execute(completed,(100,200))]==[180,150,90]
print("Workout database: 5 checks passed")
