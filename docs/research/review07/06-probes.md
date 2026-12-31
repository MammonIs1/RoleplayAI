# 复现实验附录：仅在隔离归档中，全部合成输入

对应 [恢复](03-recovery.md) 和 [身份与请求](04-identity.md) 的 J 级证据。**不是业务代码，不接 Android 真库，不用于用户文件，不是修复后的通过标准。** 故意断言冻结版反例，修复后部分断言理应失败。源码 `6228b71`，文档提交 `2441305`。Python 3.12.15 / SQLite 3.53.1；其他 SQLite 的行处理顺序可能不同，应保存实测差异。

先在独立临时目录展开上述提交的 git archive，单独提供 SDK 路径并离线运行 `./gradlew --offline --no-build-cache :app:testDebugUnitTest :app:assembleDebug`。以下只在该目录执行；先单独汇总基线 XML，后续定向运行会替换报告。

## 1. v14 与实际生成语句

将下一段另存为临时目录根的 `probe.py`，在该目录以未禁用断言的 Python 运行。以同主键行、子行集合和级联差量验证 SQL 层行为；没有调用 Room 的绑定器或备份 JSON 解码器。空字符串、占位符和缺省填充值只为满足本组 SQL 约束，不主张这些行是可用的产品实体。

```python
"""Offline probe for the R07-1 evidence appendix. No application DB is opened."""
import json, re, sqlite3
from pathlib import Path

app = Path('app')
schema = json.loads((app / 'schemas/ai.roleplay.data.db.AppDatabase/14.json').read_text())['database']
tables = {e['tableName']: e for e in schema['entities']}
dao = app / 'build/generated/ksp/debug/java/ai/roleplay/data/db/dao'
sql = {}
for f in dao.glob('*Dao_Impl.java'):
    for q, table in re.findall(r'return "(INSERT OR \w+ INTO `(\w+)` [^"]+)";', f.read_text()):
        sql[table] = q
shift = re.search(r'"(UPDATE branch_messages SET position = [^"]+)"', (dao/'MessageDao_Impl.java').read_text())[1]
parents = sorted({k['table'] for e in tables.values() for k in e['foreignKeys']})
print('SQLite, tables, FK, parents:', sqlite3.sqlite_version, len(tables), sum(len(e['foreignKeys']) for e in tables.values()), len(parents))
assert len(parents) == 10 and all(sql[t].startswith('INSERT OR REPLACE ') for t in parents)
assert sql['branch_messages'].startswith('INSERT OR ABORT ')
conn = sqlite3.connect(':memory:')
x = conn.execute
x('pragma foreign_keys=on')
assert x('pragma foreign_keys').fetchone() == (1,)
for t, e in tables.items():
    for ddl in [e] + e['indices']:
        x(ddl['createSql'].replace('${TABLE_NAME}', t))

def put(t, **kw):
    fields = {i['columnName']: (None if not i['notNull'] else 'x' if i['affinity'] == 'TEXT' else 0) for i in tables[t]['fields']}
    assert set(kw) <= set(fields)
    fields.update(kw)
    x(sql[t], [fields[c] for c in re.findall(r'`(\w+)`', sql[t])[1:]])

def snapshot():
    assert not list(x('pragma foreign_key_check'))
    return {t:list(x('select * from '+t+' order by rowid')) for t in tables}

def reset():
    conn.rollback()
    assert snapshot() == initial

put('conversations',id='D',activeBranchId='B')
put('branches',id='B',conversationId='D')
for i in ('1','2','3'):
    put('messages',id='M'+i,conversationId='D',speakerId='A'+i)
    put('message_versions',id='V'+i,messageId='M'+i,content='text'+i)
    put('branch_messages',branchId='B',position=int(i),messageId='M'+i,versionId='V'+i,locked=1,deleted=int(i=='3'))
put('providers',id='P'); put('model_configs',id='K',providerId='P')
put('characters',id='C',greeting='hello'); put('character_fields',id='F',characterId='C',fieldKey='k')
put('worlds',id='W'); put('worldbook_entries',id='E',worldId='W')
put('world_states',id='S',worldId='W',scope='global',stateKey='k')
put('memories',id='N'); put('relationships',id='R',worldId='W',conversationId='D',fromId='a',toId='b')
for i in ('1','2'):
    put('memory_events',id='N'+i,memoryId='N')
    put('world_state_history',id='S'+i,stateId='S')
    put('relationship_history',id='R'+i,relationshipId='R')
conn.commit()
initial = snapshot()
for t in parents:
    p = dict(zip([i['columnName'] for i in tables[t]['fields']], initial[t][0]))
    put(t, **p)
    result = snapshot()
    delta = {j:len(v)-len(result[j]) for j,v in initial.items() if len(v)!=len(result[j])}
    assert delta
    print('same id',t,delta)
    reset()
    assert x('update '+t+' set id=id where id=?', (p['id'],)).rowcount==1
    assert snapshot()==initial
    reset()

for mode in ('replace','update'):
    if mode=='replace': put('memories',id='N',pinned=1)
    else: x("update memories set pinned=1 where id='N'")
    put('world_state_history',id='S3',stateId='S')
    if mode=='replace':
        put('world_states',id='S',worldId='W',scope='global',stateKey='k',valueJson='new')
        put('relationships',id='R',worldId='W',conversationId='D',fromId='a',toId='b',stage='new')
    else:
        x("update world_states set valueJson='new' where id='S'")
        x("update relationships set stage='new' where id='R'")
    put('relationship_history',id='R3',relationshipId='R')
    values = [[r[0] for r in snapshot()[t]] for t in ('memory_events','world_state_history','relationship_history')]
    print(mode, values)
    assert values == ([[],[],['R3']] if mode=='replace' else [['N1','N2'],['S1','S2','S3'],['R1','R2','R3']])
    reset()

put('character_fields',id='F2',characterId='C',fieldKey='k')
put('world_states',id='S2',worldId='W',scope='global',stateKey='k')
put('relationships',id='R2',worldId='W',conversationId='D',fromId='a',toId='b')
print('natural collisions:',[(t,[r[0] for r in snapshot()[t]]) for t in ('character_fields','world_states','world_state_history','relationships','relationship_history')])
assert not snapshot()['world_state_history'] and not snapshot()['relationship_history']
reset()
for i in ('R2','R3'): put('relationships',id=i,worldId=None,conversationId='D',fromId='a',toId='b')
assert len(snapshot()['relationships'])==3
print('worldId null pair',x('select count(*) from relationships where worldId is null').fetchone())
reset()
for name, callback in [
    ('position (tombstone)',lambda:put('branch_messages',branchId='B',position=3,messageId='M4',versionId='V4')),
    ('message',lambda:put('branch_messages',branchId='B',position=4,messageId='M1',versionId='V1')),
    ('shift 1..3',lambda:x(shift,('B',1)))]:
    try:
        with conn:
            put('messages',id='M4',conversationId='D'); put('message_versions',id='V4',messageId='M4')
            callback()
    except sqlite3.IntegrityError as err:
        print(name,err)
        assert 'UNIQUE' in str(err) and snapshot()==initial
    else: raise AssertionError(name)
x(shift,('B',3))
assert x('select max(position) from branch_messages').fetchone()==(4,)
reset()
put('conversations',id='Other');put('messages',id='MX',conversationId='Other',speakerId='OtherSpeaker')
put('message_versions',id='VX',messageId='MX',content='OtherText')
put('branch_messages',branchId='B',position=4,messageId='MX',versionId='V1')
snapshot()
row=x('''select b.conversationId,m.conversationId,m.speakerId,v.messageId,v.content from branch_messages bm join branches b on b.id=bm.branchId left join messages m on m.id=bm.messageId left join message_versions v on v.id=bm.versionId where bm.position=4''').fetchone()
assert row==('D','Other','OtherSpeaker','M1','text1')
print('foreign_key_check clean despite mismatched join:',row)
reset()
print('all probes finished; fixtures restored')
```

另以全新 Python 进程在相同目录运行下段，模拟 M4/V4 独立提交，并核对正文所引 DAO 的筛选条件。此段会先重跑上面整组。

```python
from probe import *
put('messages',id='M4',conversationId='D'); conn.commit()
put('message_versions',id='V4',messageId='M4'); conn.commit()
try:
    with conn: x(shift,('B',2))
except sqlite3.IntegrityError as e: print('separate commits shift >=2',e)
else: raise AssertionError()
print('remaining M4 V4 BM4',tuple(x('select count(*) from '+q).fetchone()[0] for q in ["messages where id='M4'","message_versions where id='V4'","branch_messages where messageId='M4'"]))
assert not list(x('pragma foreign_key_check'))
put('world_states',id='Sx',worldId='W',scope='conversation:Other',stateKey='localOther')
put('memories',id='Nagent',conversationId='D',ownerId='other_agent',factClass='confirmed')
put('memories',id='Ntime',conversationId='D',expiresAt=1,factClass='confirmed')
put('memories',id='Nnone',conversationId='D',ownerId=None,subject='test',factClass='confirmed')
print('postturn DAO candidates',[r[0] for r in x("select * from memories where conversationId='D' or conversationId IS NULL order by pinned desc,weight desc")],[r[0] for r in x("select * from world_states where worldId='W'")])
print('bySubject global',list(x("select id from memories where ownerId='global' and subject='test' and factClass!='expired'")))
```

## 2. JVM 四组反例

仅在临时副本 `app/src/test/java/ai/roleplay/domain/prompt/RoleplayPromptBuilderTest.kt` **测试类内部、FakeCharacterDao 之前**加入下列方法，复用该文件已有 fake DAO 和测试数据。运行 `./gradlew --offline --no-build-cache :app:testDebugUnitTest --tests 'ai.roleplay.domain.prompt.RoleplayPromptBuilderTest.r07_*'`。第二次复核包含 3000 默认值对照。这里调用真正的请求构造函数但不调用模型；`secondary` 的 context 特意是常量，区别于另测的 DAO 查询。

```kotlin
    @Test fun r07_budget() {
        val text = "山".repeat(100)
        val e = entry("e", "项", text, always=true).copy(tokenBudget=1)
        assertEquals(100, ai.roleplay.core.token.TokenEstimator.estimate(text))
        assertTrue(PromptEngine.activateEntries(listOf(e.copy(tokenBudget=null)), "", 1).isEmpty())
        val b = RoleplayPromptBuilder(FakeCharacterDao(mutableMapOf("c1" to character())), FakeWorldDao(listOf(e)), FakeMemoryDao(listOf()), FakeRelationshipDao(listOf()), FakeKnowledgeDao(listOf()), FakePromptDao(listOf()))
        val built = b.buildFor("conv1","c1", emptyList(),worldBookBudget=1)
        val m = built.modules.first { it.type == "worldbook" }
        println("world: actual=${m.tokens} full=${text in m.content} total=${built.totalTokens}")
        assertTrue(m.tokens>100 && text in m.content && built.totalTokens<3000)
    }

    @Test fun r07_trigger() {
        val s = WorldStateEntity(id="s1",worldId="w1",stateKey="season",valueJson="winter")
        val t = s.copy(id="s2",scope="conversation:conv1",valueJson="summer")
        val e = entry("e", "条件", "hello", always=true).copy(activationConditionsJson="""[{"type":"state","key":"season","value":"summer"}]""")
        fun active(row:WorldbookEntryEntity,vararg states:WorldStateEntity)= PromptEngine.activateEntries(listOf(row),"",80,states.toList()).size
        val hits = listOf(active(e,s,t),active(e,t,s),active(e.copy(activationConditionsJson="broken")),active(e.copy(activationConditionsJson="""[{"type":"unknown"}]""")),active(e.copy(alwaysActive=false),t))
        println("hits=$hits")
        assertEquals(listOf(0,1,1,1,0),hits)
        val a = entry("a", "a", "bridge", always=true).copy(recursive=true)
        val b = entry("b", "b", "child", keywords="""["bridge"]""").copy(refEntryIdsJson="""["c"]""")
        val c = entry("c", "c", "end")
        assertEquals(listOf("a","b","c"),PromptEngine.activateEntries(listOf(a,b,c),"",80).map{it.id})
    }

    @Test fun r07_secondary() {
        val dao = FakePromptDao(listOf())
        val b = RoleplayPromptBuilder(FakeCharacterDao(mutableMapOf("c1" to character().copy(promptOverride="R07_ROLE"))), FakeWorldDao(), FakeMemoryDao(listOf(memory("m","R07_MEMORY_TAG"))), FakeRelationshipDao(listOf()), FakeKnowledgeDao(listOf()), dao, personaProvider={"R07_PERSONA"}, authorNoteProvider={"R07_NOTE"})
        val built = b.buildFor("conv1","c1", listOf(ChatMessage("user","hello",sourceVersionId="v1")))
        b.recordBuild("conv1",null,built)
        val log = dao.latestBuild("conv1")!!
        assertFalse(log.finalMessagesJson.contains("R07_"))
        assertTrue(log.modulesJson.contains("R07_MEMORY_TAG"))
        val turn = ai.roleplay.ui.chat.TurnMessages(built.messages,ai.roleplay.ui.chat.TurnSearch("v1","R07_SEARCH"))
        assertTrue(turn.request.any { it.content.contains("R07_SEARCH") })
        val req = ai.roleplay.domain.memory.PostTurnUpdater.extractionRequest("model", "system", "context",turn.afterReply("reply"))
        val body = req.messages.last().content
        listOf("R07_ROLE","R07_MEMORY_TAG","R07_PERSONA","R07_NOTE","reply").forEach { assertTrue(it, it in body) }
        assertFalse("R07_SEARCH" in body)
        println("default saved marker: modules yes, final no; secondary includes role+memory+persona+note, not temporary search")
    }

    @Test fun r07_pinned() {
        val b=RoleplayPromptBuilder(FakeCharacterDao(), FakeWorldDao(), FakeMemoryDao(listOf()), FakeRelationshipDao(listOf()), FakeKnowledgeDao(listOf()), FakePromptDao(listOf()))
        val built=b.buildFor("conv1",null,listOf(ChatMessage("assistant","山".repeat(100),pinned=true),ChatMessage("user","新",sourceVersionId="new")),budgetTokens=30)
        assertTrue(built.totalTokens>built.budgetTokens)
        assertFalse(built.messages.any { it.sourceVersionId=="new" })
        assertEquals(1,ai.roleplay.ui.chat.TurnMessages(built.messages,null).request.size)
        assertTrue(runCatching { ai.roleplay.ui.chat.TurnMessages(built.messages,ai.roleplay.ui.chat.TurnSearch("new","search")) }.isFailure)
        println("pinned: actual=${built.totalTokens}; roles=${built.messages.map{it.role}}")
        val live=b.buildFor("conv1",null,listOf(ChatMessage("assistant","山".repeat(3001),pinned=true),ChatMessage("user","新",sourceVersionId="new")))
        assertEquals(3000,live.budgetTokens)
        assertEquals(3001,live.totalTokens)
        assertTrue(ai.roleplay.ui.chat.TurnMessages(live.messages,null).request.single().role=="assistant")
        println("default pinned: actual=${live.totalTokens} budget=${live.budgetTokens}; roles=${live.messages.map{it.role}}")
    }
```
