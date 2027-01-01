# 既有角色头像｜关库后核对的顺序实验

[结果与验收边界](45-portrait.md) · 2027-01-01 +0800。`4d9e682` 全新归档，应用同 `6228b71`。11:28:45 离线构建调试包，原 89 套 963 项零错败跳。11:29:25 初跑；11:30:53 同组终版含新增的晚到移除与同次提交，42 个库，不重复计数。Python 3.12.15，宿主 SQLite 3.53.1。**没有运行 Android、读取真实资料、调用系统选择器或写产品补丁。**

## 复跑

在已有依赖和 SDK 的构建机仓库根执行。下方 Python 原样保存到临时根，不用优化模式。每个样本只在新的 `/tmp` 子目录创建自己的库与假文件。固定提交、脚本和操作数，不使用真实 ID 或路径。输出包括故意复现错误的断言，不计入项目测试。

```sh
set -eo pipefail
d=$(mktemp -d)
mkdir "$d/base"
git archive 4d9e682 app gradle gradlew settings.gradle.kts build.gradle.kts gradle.properties | tar -xC "$d/base"
# 把下段保存为 "$d/portrait.py"
cd "$d/base"
printf '%s\n' 'sdk.dir=/root/android-sdk' > local.properties
./gradlew --offline --no-build-cache --max-workers=1 --stacktrace :app:testDebugUnitTest :app:assembleDebug
python3 ../portrait.py
```

**与应用相同的部分。** 取 v14 导出的 `characters`、`character_fields` 和唯一索引，外键开。提取此次 KSP 的 `CharacterDao_Impl.java` 45、94、119、177、342 行原 SQL，依列序代入。现版移除对应 `put`，查旧行、旧行存在时普通保存用 `get` 和 `full`，旧 ID 查无行再保存用 `put`。普通编辑只改名，无新字段；开场白非空，规则为空数组，其余用兼容默认值。执行顺序和参数由脚本排定，不是 JVM 驱动 ViewModel。结果逐库核 13 列、两字段各 10 列或按预期缺失、外键、原文件和当前引用的字节。

**只作反证的部分。** `avatar`、`name-only`、`both` 是假设的定列写；没有项目中可调用的方法。用固定时间 8 隔离写序差异，不能从此推断生产毫秒碰撞频率。`C.jpg` 是相对占位名，代表旧图已在固定文件；`g2/g3` 是两份独立文件名。字节 `OLD/NEW`、`B/D` 等只是标志。没有图片解码、持久写屏障、故障文件系统、跨进程竞争或 URI 授权验证。语句按指定顺序串行，关连接使未提交事务回滚，另开连接读回，不是断电或 Android 冷启。

```python
from pathlib import Path
from tempfile import TemporaryDirectory, mkdtemp
from contextlib import contextmanager
import sqlite3, json, re

schema = json.loads(Path('app/schemas/ai.roleplay.data.db.AppDatabase/14.json').read_text())['database']
java = Path('app/build/generated/ksp/debug/java/ai/roleplay/data/db/dao/CharacterDao_Impl.java').read_text()
if not __debug__: raise SystemExit('enable assertions')
assert schema['version'] == 14
scratch = TemporaryDirectory(dir='/tmp')
reopened = set()
put, field, full = re.findall(r'return "((?:INSERT|UPDATE)[^"]+)";', java)
get, = re.findall(r'"(SELECT \* FROM characters WHERE id = \?)"', java)
drop, = re.findall(r'"(DELETE FROM characters WHERE id = \?)"', java)
A, B, D = 'C.jpg', 'g2', 'g3'
old = ('C','旅客',A,None,None,None,None,'你好','[]','{}','{}',1,8)
fields = [('F'+str(i),'C','k'+str(i),'v','text','"ok"',i,i,1-i,0) for i in range(2)]

def open_db(p):
    c = sqlite3.connect(p/'trial.db', isolation_level=None)
    c.execute('PRAGMA foreign_keys=ON')
    assert c.execute('PRAGMA foreign_keys').fetchone() == (1,)
    return c

def read(c):
    return c.execute(get, ('C',)).fetchone()

@contextmanager
def trial(initial=old):
    p = Path(mkdtemp(dir=scratch.name))
    c = open_db(p)
    for e in schema['entities']:
        if (t := e['tableName']) in ('characters','character_fields'):
            for x in [e]+e['indices']:
                c.execute(x['createSql'].replace('${TABLE_NAME}',t))
    c.execute(put,initial)
    c.executemany(field,fields)
    (p/A).write_bytes(b'OLD')
    try:
        yield c,p
    finally:
        c.close()  # 未提交则回滚；不是断电

def check(p, expected, f=fields, image=b'OLD', original=b'OLD'):
    assert p not in reopened
    reopened.add(p)
    c = open_db(p)
    try:
        assert read(c) == expected, (read(c),expected)
        assert list(c.execute('SELECT * FROM character_fields ORDER BY sortOrder')) == f
        assert list(c.execute('PRAGMA foreign_key_check')) == []
        assert (p/A).read_bytes() == original
        ref = expected and expected[2]
        assert ((p/ref).read_bytes() if ref else None) == image
    finally:
        c.close()

def avatar(c, ref, base=A):  # 备选 SQL，仅改头像，空值也比较
    return c.execute('UPDATE characters SET avatarUri=? WHERE id=? AND avatarUri IS ?',
                     (ref,'C',base)).rowcount

def named(row):
    return (row[0],'渡工',*row[2:])

def changed(ref, row=old):
    return (*row[:2],ref,*row[3:])

def save(c, snapshot):  # 普通既有编辑：只改名，固定同一毫秒
    if snapshot is None:  # 旧 ID 已删，仍从编辑器送出旧开场白等可见项
        return c.execute(put,(*named(changed(None))[:-2],8,8)).rowcount
    return c.execute(full, (*named(snapshot),'C')).rowcount

# 只用字节标志模拟素材。picker 返回空时未打开输出；short 在首字节后中断。
for distinct in (False, True):
    marks = []
    for stop in ('picker','short','dismiss','rollback','accepted'):
        with trial() as (c,p):
            dst = B if distinct else A
            if stop != 'picker':
                try:
                    with (p/dst).open('xb' if distinct else 'wb') as out:
                        out.write(b'N')
                        if stop == 'short': raise OSError('cut')
                        out.write(b'EW')
                except OSError as exc:
                    assert stop == 'short' and str(exc) == 'cut'
                if stop in ('rollback','accepted'):
                    assert (p/dst).read_bytes() == b'NEW'
                    c.execute('BEGIN')
                    assert avatar(c,dst) == 1
                    if stop == 'accepted': c.commit()
        a = b'OLD' if distinct or stop=='picker' else b'N' if stop=='short' else b'NEW'
        ref = dst if stop=='accepted' else A
        visible = a if ref==A else b'NEW'
        check(p,changed(ref),image=visible,original=a)
        if distinct and stop!='picker':
            assert (p/B).read_bytes() == (b'N' if stop=='short' else b'NEW')
        marks.append(visible.decode())
    print('fresh' if distinct else 'fixed', *marks)

# A→B 或移除。R,S 为普通保存查、写；X 为头像写。窄对照不带头像。
for action in ('present-remove','switch','remove'):
    ref = {'present-remove':'','switch':B,'remove':None}[action]
    for how in (('full',) if action=='present-remove' else ('full','name-only')):
        result = []
        for order in ('XRS','RXS','RSX'):
            with trial() as (c,p):
                if ref == B: (p/B).write_bytes(b'NEW')
                for event in order:
                    if event=='R': snap = read(c)
                    if event=='X':
                        if action=='present-remove': c.execute(put,changed('',read(c)))
                        else: assert avatar(c,ref) == 1
                    if event=='S':
                        if how=='full': assert save(c,snap) == 1
                        else: assert c.execute('UPDATE characters SET name=? WHERE id=? AND name=?',
                                               ('渡工','C',snap[1])).rowcount == 1
            final = A if order=='RXS' and how=='full' else ref
            check(p,named(changed(final)),[] if action=='present-remove' else fields,
                  b'OLD' if final==A else b'NEW' if final==B else None)
            result.append('old' if final==A else 'new' if final==B else 'none')
        print(action,how,*result)

# 删除在普通保存查之前、之后；仅假角色。U 为现版延迟移除，X 为定列移除。
for order in ('DRS','RDS','RDU','RDX'):
    with trial() as (c,p):
        for e in order:
            if e=='R': snap=read(c)
            if e=='D': c.execute(drop,('C',))
            if e=='S': n=save(c,snap)
            if e=='U': n=c.execute(put,changed('',snap)).rowcount
            if e=='X': n=avatar(c,None,snap[2])
    expected = {'DRS':(*named(changed(None))[:-2],8,8),'RDU':changed('')}.get(order)
    assert n == int(expected is not None)
    check(p,expected,[],None)
    print(order,n)

# 同一次明确保存同时改图和名字。两写都在事务内，但 0 行不是 SQL 错误。
for conflict in (False,True):
    for strict in (False,True):
        with trial() as (c,p):
            snap = read(c)
            (p/B).write_bytes(b'NEW')
            if conflict: c.execute("UPDATE characters SET name='船主' WHERE id='C'")
            c.execute('BEGIN')
            x = avatar(c,B,snap[2])
            y = c.execute('UPDATE characters SET name=? WHERE id=? AND name=?',
                          ('渡工','C',snap[1])).rowcount
            if strict and (x,y)!=(1,1): c.rollback()
            else: c.commit()
        assert (x,y)==(1,int(not conflict))
        expected = list(named(changed(B)))
        if conflict: expected[1]='船主'
        if conflict and strict: expected[2]=A
        check(p,tuple(expected),image=b'NEW' if expected[2]==B else b'OLD')
        print('both',int(conflict),int(strict),x,y,*expected[1:3])

# 同一编辑先选 B 后选 D，均据 A。无本地意图筛选时，两次都尝试成为正式版本。
for mode in ('ref','current','dismiss','failed'):
    outcomes = []
    for order in ((B,D),(D,B)):
        with trial() as (c,p):
            wanted = None if mode=='dismiss' else D
            for g in order:
                body = b'B' if g==B else b'!' if mode=='failed' else b'D'
                (p/g).write_bytes(body)
                valid = (p/g).read_bytes() in (b'B',b'D')
                if valid and (mode=='ref' or wanted==g):
                    avatar(c,g)
        winner = order[0] if mode=='ref' else D if mode=='current' else A
        check(p,changed(winner),image={A:b'OLD',B:b'B',D:b'D'}[winner])
        outcomes.append(winner)
    print(mode,*outcomes)

# 持久引用连同其余 12 列回到原值；晚到者按旧值比较，仍获准。
with trial(changed(None)) as (c,p):
    base = read(c)
    (p/B).write_bytes(b'B')
    (p/D).write_bytes(b'D')
    assert avatar(c,D,None) == avatar(c,None,D) == 1
    assert read(c) == base
    n = c.execute('UPDATE characters SET avatarUri=? WHERE id=? AND avatarUri IS ? AND updatedAt=?',
                  (B,'C',base[2],base[-1])).rowcount
    assert n==1
check(p,changed(B),image=b'B')
print('empty-again',n)
assert len(reopened)==42
print('reopened',len(reopened))
scratch.cleanup()
```

## 实际输出

```text
fixed OLD N NEW NEW NEW
fresh OLD OLD OLD OLD NEW
present-remove full none old none
switch full new old new
switch name-only new new new
remove full none old none
remove name-only none none none
DRS 1
RDS 0
RDU 1
RDX 0
both 0 0 1 1 渡工 g2
both 0 1 1 1 渡工 g2
both 1 0 1 0 船主 g2
both 1 1 1 0 船主 C.jpg
ref g2 g3
current g3 g3
dismiss C.jpg C.jpg
failed C.jpg C.jpg
empty-again 1
reopened 42
```

- 10 库：`fixed/fresh` 各按选择器返回空、首字节后失败、复制后放弃、未提交关闭、提交关闭排列。输出为重开按引用读到的字节；未被引用的独立文件另验仍在。
- 15 库：每行按 `XRS/RXS/RSX`；X 是一次头像读写整体，R/S 是普通改名的查/写。`none` 表示无图，实存空串（现版）或 NULL（候选），逐值断言。现版行不等于模拟安卓的所有调度。
- 4 库：D 是删角色，R 查，S 普通保存，U 现版移除，X 定列移除。输出是最后写的影响数，两个命中 1 的例子都已被删后再插，不是成功更新。
- 4 库：`both` 依次为改名有无冲突、是否严格回滚、写图和改名各命中几行、重开姓名和引用。`1 0` 为部分命中，未主动回滚就提交了第一项。
- 8 库：`ref/current/dismiss/failed` 各按二先完成、三先完成。只比旧引用、再限定仍要第三张、已放弃、第三张无效。后面三种是对“只有本次认可的有效选择才可提交”的顺序建模，并未实现或验证事件投递机制。
- 1 库：`empty-again` 先从 NULL 切到第三张再移除，在所有列都相同的条件下按旧引用及相同时间写第二张，仍命中 1。单比值不等于核过代次。
