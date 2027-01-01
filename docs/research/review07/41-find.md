# 找“读书夜入场”，第一行该给哪一份？

[方向与选择](40-direction.md) · R07-5。以下是对**拟议索引**的反证，不是 Android 搜索、独立用户试用或实际数据分布。现版本地消息搜索另见 [26](26-return.md)。模型不接网络。只给文字线索，不把正确行、正确入口、上次访问位置或从一条记录到答案的链接交给排序。评分另用预先列出的目标。已有谈话、作品、参与者的分组关系是各案共有的输入，**不是从正文自动推断关系**。

## 条件与可复跑脚本

把唯一一段 Python 在空目录另存后以 Python 3.7+ 运行即可，无第三方依赖。每行依次是试件编号、谈话、稿件或场次、当事人、显示文字；缺项用 `-`，不能把所有匿名项硬塞进同一组。名称和别称在词典里。两位阿芜同名不同人；同名简报分周五、周六；同一份稿有多个版本和多个未决动作。`x` 是原本无权读取的负对照。所有可查字段对所有方案完全相同。编号不参与文字匹配。

固定按列表从新到旧，不打语义分；本地仅做逐词子串 AND。先过滤读权、再匹配单行，之后才归组。F 不折叠，A 按谈话，B 按稿或场次，C 按人；同组保留最近一条命中的可见文字，组可展开。**出现**指前 k 个名额直接展示正确行；**可展开**只要求正确行在前 k 组里，不保证知道该展开哪组。名额不等于一屏；没有用不同标题行高偏袒一案。比较 k=1、3、5 和不限，另将完整顺序逐个循环移位，测试结论是否依赖“最新”。不拿移位作新用户样本。

```python
from collections import defaultdict

names = dict(h='排期', e='校阅', s='排练', t='订票', n='读书夜 简报 周五',
             p='读书夜 海报 周五', u='读书夜 简报 周六', a='北渡 初遇',
             b='北渡 重逢', v='阿芜 旅客', w='阿芜 渡工', k='林澈 校阅员',
             l='林澈 编辑', f='剧社', j='场馆', z='读书夜 台本', y='读书夜 票', none='')
rows = [line.split(maxsplit=4) for line in '''x e n k 第七稿 入场 私有暗记
01 h n l 第八稿 入场 改稿
02 e n k 第七稿 入场 待核
03 h p l 第二稿 入场 待核
04 s a w 阿芜 看信 待核
05 t y j 入场 凭票
06 s z f 第一稿 入场 旁白
07 h u l 第七稿 入场 改稿
08 s b v 阿芜 读信 改稿
09 e n l 第六稿 开场 更正
10 - - - 入场 和开场有什么差别
11 s a v 阿芜 只见信封
12 s b w 阿芜 保管信封
13 e p k 第一稿 开场 更正
14 e n k 第七稿 开场 收到半句
15 t n j 第七稿 入场 场馆回函
16 h u k 第六稿 开场 更正
17 s z v 第一稿 开场 台词
18 - - - 没有署名的原始摘录
19 e u k 第七稿 入场 已核
20 h n l 第六稿 入场 原件'''.splitlines()]

def view(data, deny):
    return [(r, ' '.join([names[x] for x in r[1:4] if x!='-']+[r[4]]))
            for r in data if r[0] not in deny]

def key(r,axis): return r[axis] if r[axis]!='-' else ('anon',r[0])
def match(text,q): return all(w in text for w in q.split())
def find(data,q,axis):
    groups=defaultdict(list)
    for r,text in data:
        if match(text,q): groups[key(r,axis)].append(r[0])
    return list(groups.values())

# Answers are known only to the evaluator. A cue can match other rows too.
queries=[('读书夜 入场','15'),('简报 周五','02'),('排期 入场','20'),
         ('读书夜 更正','13'),('阿芜 信','11'),('北渡 渡工','12'),
         ('初遇 阿芜','04'),('林澈 第七稿','19'),('第七稿 开场','14'),
         ('简报 周六','07'),('没有署名','18'),('入场','10')]
data=view(rows,{'x'}); assert len(data)==20
miss=['私有暗记','旅客 看信','周六 半句','初遇 读信','申领']
for q in miss: assert not find(data,q,0)
assert not find(view(rows,{'x','14'}),'半句',0)
assert not find(data,'进场',0) # paraphrase deliberately missed
assert len(find(data,'',3))==len({r[3] for r,_ in data if r[3]!='-'})+2
print('matches',*[len(find(data,q,0)) for q,_ in queries])

def score(d,axis,k):
    seen=reach=0
    for q,target in queries:
        groups=find(d,q,axis)
        assert sum(target in g for g in groups)==1
        seen+=any(target==g[0] for g in groups[:k]); reach+=any(target in g for g in groups[:k])
    return seen,reach

for axis,name in enumerate('FABC'):
    shifts=[score(data[i:]+data[:i],axis,3) for i in range(len(data))]
    print(name,'direct/expand',*[score(data,axis,k) for k in [1,3,5,20]],
          'shift min/max',*[(min(col),max(col)) for col in zip(*shifts)])
    print(' ',find(data,'读书夜 入场',axis))
    bad=defaultdict(list)
    for r,text in data: bad[key(r,axis)].append(text)
    # Rejected variant: words from DIFFERENT hits within a group.
    print(' bad joins',[(q,sum(match(' '.join(g),q) for g in bad.values())) for q in miss])

# Compare the actual inspected row only after an explicit local mark. No text in mark.
reviewed=('14',7,'e',1) # record, draft revision, discussion, source generation
def restore(mark,current,visible):
    return current[0] if visible and current==mark else None
for i in range(3):
    assert restore(reviewed,reviewed,True)=='14'
    assert restore(reviewed,reviewed,False) is None
    for pos in range(4):
        other=list(reviewed);other[pos]=['02',8,'h',2][pos]
        assert restore(reviewed,tuple(other),True) is None
print('known mark x3: exact only')
```

## 结果

2027-01-01 10:14:49 +0800，Python 3.12.15，本地运行。下列是同一组十二题，不是独立的十二个人。命中数依次为 `9 6 4 3 4 2 2 4 1 3 1 10`。仅两题独一命中，仍不能推断可自动打开，更不表示有权用来发问。

10:26:05 与 10:42:27（同日 +0800）分别复跑，输出逐字一致。脚本可重复不代表换一批记录仍会这样排。四种方案都先按同一时间顺序匹配，**首个展示的必是同一行**，因此首位直接出现数相等是构造结果；组内首行之外的目标才会产生差异。这里比较的是搜索结果怎么收拢，**不是**已经做出 A/B/C 三套首页让人试用。

| 每格为直接出现 / 可展开到 | 前一 | 前三 | 前五 | 不限 | 前三，20 次移位的直接范围 / 可展开范围 |
|---|---|---|---|---|---|
| F 每次出现都分列 | 4 / 4 | 8 / 8 | 10 / 10 | 12 / 12 | 8～11 / 8～11 |
| A 合并谈话 | 4 / 9 | 5 / 11 | 6 / 12 | 6 / 12 | 4～8 / 11～12 |
| B 合并作品或场次 | 4 / 8 | 6 / 11 | 6 / 11 | 7 / 12 | 6～9 / 10～12 |
| C 合并当事人 | 4 / 7 | 6 / 11 | 7 / 12 | 7 / 12 | 5～10 / 11～12 |

**最值得保留的反例是第一题。** 目标是场馆回函 `15`。只记得「读书夜 入场」，按稿聚合，第一组就对了：`[01,02,15,20]`，但露在面上的却是第八稿 `01`。按谈话聚合，它在第三组 `[05,15]`，看到的是票。全展开逐处列，`15` 排第七，也不算方便。若只记得的是“进场”而不是“入场”，这个匹配器一个也找不到。**所以不把按稿的续做目录兼作搜索结果页。** 从目录直接回稿，从搜索先看每一次实际命中的原句、它属于哪份、哪一版、谁留下的；需要省空间再按人、谈话或稿收拢。加词“场馆”能减少候选，但测试不能预先替人记得场馆。

反过来，若把同组资料先连起来再做 AND，“旅客 看信”在谈话和场次各出现一个假命中，“周六 半句”在谈话和人各一个，“初遇 读信”也在谈话和人各一个。F 三题全无。**同组只能表示附近还有东西，不表示同一处发生过这件事。** 这不是自然语言理解测试；同一行写“旅客没有看信”，也能被此匹配器找到。目录可以协助探索，不能拿命中替人判真、决定人物所知或替代模型权限。“申领”原本不存在；私有暗记及撤权后半句无命中是预过滤的结果，不是应用防护已通过。

**已知回程是另一实验。** `restore` 按预先明确标记核对，三轮都只允许同一记录、稿次、谈话和来源代次，改动任一或不可见均不直接返回。它只说明一个对照策略的拒绝条件，既没测人第三次还记不记得，也没模拟同时改写、VM、索引刷新、篡改或重建。产品需在完全不知道目标 ID、没有给候选两两关系的情况下，让人第一次找回；隔开其它工作后第三次再找。用不同目标交叉轮换，不把上一次学过的答案算作界面优势。

**改判线**：若逐处列让人淹没在重复结果里，按稿展开却能在同样小的窗口更快找到正确版本、说对用途和出处，且不增加错取，才把分组升为默认。若同一层检索就能解决跨会话找回，独立“续做”也没有改善已留稿的再编辑和未决处理，取消它的一级地位。不因这套排列的 8 对 6 固化导航。
