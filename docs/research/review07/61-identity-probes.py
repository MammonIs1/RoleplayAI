"""In a fresh eeaf6b7 archive generate a local JVM probe. With `check`, replay its
actual rows through generated SQL. No Android storage, credentials or network.
See 61-identity.md for scope and commands. The SQL replay does not use a real Room.
"""
from hashlib import sha256
import json
from pathlib import Path
import re
import sqlite3
import sys
from tempfile import TemporaryDirectory
import xml.etree.ElementTree as ET


def replay():
    result = ET.parse('app/build/test-results/testDebugUnitTest/'
                      'TEST-ai.roleplay.ui.chat.Identity59Test.xml').getroot()
    assert [int(result.get(k)) for k in ('tests', 'failures', 'errors', 'skipped')] == [3, 0, 0, 0]
    groups = {}
    for line in result.findtext('system-out').splitlines():
        if line.startswith('ROWS '):
            _, name, payload = line.split(' ', 2)
            assert name not in groups
            groups[name] = json.loads(payload)
        elif line.startswith('CASE '):
            print(line)
    assert groups.keys() == {'local', 'incoming', 'joined', 'empty'}
    schema = json.loads(Path('app/schemas/ai.roleplay.data.db.AppDatabase/14.json').read_text())['database']
    ksp = Path('app/build/generated/ksp/debug/java/ai/roleplay/data/db/dao')
    inserts = {}
    for path in ksp.glob('*Dao_Impl.java'):
        for sql, table, cols in re.findall(r'return "(INSERT OR \w+ INTO `([^`]+)` \(([^)]+)\) VALUES [^"]+)";', path.read_text()):
            inserts[table] = (sql, cols.replace('`', '').split(','))

    with TemporaryDirectory() as tmp:
        db = Path(tmp) / 'synthetic.db'

        def open_db():
            conn = sqlite3.connect(db)
            conn.execute('PRAGMA foreign_keys=ON')
            assert conn.execute('PRAGMA foreign_keys').fetchone() == (1,)
            return conn

        def write(conn, sample):
            for table, rows in groups[sample].items():
                sql, cols = inserts[table]
                for row in rows:
                    assert row.keys() == set(cols)
                    conn.execute(sql, [row[c] for c in cols])

        def check(conn, name):
            assert not conn.execute('PRAGMA foreign_key_check').fetchall()
            count = 0
            for table, rows in groups[name].items():
                cols = inserts[table][1]
                actual = conn.execute('SELECT `' + '`,`'.join(cols) + '` FROM `' + table + '`').fetchall()
                expected = [tuple(row[c] for c in cols) for row in rows]
                assert sorted(actual) == sorted(expected), table
                count += len(rows)
            sig = conn.execute('SELECT c.name, c.worldId, v.content, m.ownerId, r.fromId FROM messages h '
                               'JOIN characters c ON c.id=h.speakerId JOIN message_versions v ON v.messageId=h.id '
                               'JOIN memories m ON m.conversationId=h.conversationId '
                               'JOIN relationships r ON r.conversationId=h.conversationId').fetchall()
            print('SQL', name, count, sig)

        for initial, incoming, final in [('local', 'incoming', 'joined'), (None, 'empty', 'empty')]:
            conn = open_db()
            for e in schema['entities']:
                for obj in [e, *e['indices']]:
                    conn.execute(obj['createSql'].replace('${TABLE_NAME}', e['tableName']))
            if initial:
                with conn:
                    write(conn, initial)
                check(conn, initial)
            with conn:
                write(conn, incoming)
            conn.close()
            conn = open_db()
            check(conn, final)
            conn.close()
            db.unlink()  # Only the temporary database made here.


if Path('.git').exists() or not __debug__:
    raise SystemExit('Use a fresh archive, not a checkout; enable Python assertions')
if sys.argv[1:] == ['check']:
    replay()
    raise SystemExit
if sys.argv[1:]:
    raise SystemExit('Only optional argument: check')
dest = Path('app/src/test/java/ai/roleplay/ui/chat/Identity59Test.kt')
if not dest.parent.is_dir() or dest.exists():
    raise SystemExit('Expected a fresh archive')


def fixed(path, digest):
    raw = (Path('app/src/main/java/ai/roleplay') / path).read_bytes()
    if sha256(raw).hexdigest() != digest:
        raise SystemExit(f'Unexpected source: {path}')
    lines = raw.decode().splitlines()
    return lambda a, b: '\n'.join(lines[a-1:b]) + '\n'


data = fixed('ui/data/DataManageScreen.kt', '9b4a843618847aa3bc59c07dbbbb9ef29d97aa3b87c0d7c98eb3bb6e64b4e3cc')
post = fixed('domain/memory/PostTurnUpdater.kt', '6ae3b44561defeb3d87f830eb2cf7cd35aadb209d224648070990306d070025a')
fixed('data/db/dao/DomainDaos.kt', '0fdd4a359f37ff870ebf1277f8f0b26a9945165e839d3bb1fe672f8aaac63227')
src = r'''package ai.roleplay.ui.chat
import ai.roleplay.data.db.dao.*
import ai.roleplay.data.db.entity.*
import ai.roleplay.domain.export.ConversationExporter
import ai.roleplay.domain.memory.MemoryEngine
import ai.roleplay.domain.prompt.RoleplayPromptBuilder
import ai.roleplay.domain.provider.ChatMessage
import ai.roleplay.domain.repo.BranchMessageFullRow
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Test
import java.util.UUID
import java.lang.reflect.Proxy
import java.lang.reflect.Modifier

class Identity59Test {
  private class Rig {
    // Only the populated tables below. Incoming overlap is confined to characters,
    // worlds and their re-supplied entries; no claim of generic cascade emulation.
    val people = linkedMapOf<String, CharacterEntity>()
    val worlds = linkedMapOf<String, WorldEntity>()
    val entries = linkedMapOf<String, WorldbookEntryEntity>()
    val memoriesList = mutableListOf<MemoryEntity>()
    val events = mutableListOf<MemoryEventEntity>()
    val relations = mutableListOf<RelationshipEntity>()
    val changes = mutableListOf<RelationshipHistoryEntity>()
    val conv = mutableListOf<ConversationEntity>()
    val msgsList = mutableListOf<MessageEntity>()
    val versions = mutableListOf<MessageVersionEntity>()
    val branches = mutableListOf<BranchEntity>()
    val links = mutableListOf<BranchMessageEntity>()
    private inline fun <reified T> proxy(crossinline run:(String, Array<out Any?>)->Any?):T =
      Proxy.newProxyInstance(T::class.java.classLoader,arrayOf(T::class.java)) { _,m,a ->
        run(m.name,a ?: emptyArray())
      } as T
    val characterDao=proxy<CharacterDao> { m,a -> when(m){
      "all"->people.values.sortedByDescending{it.updatedAt}; "get"->people[a[0]]
      "allFields","fieldsOf"->emptyList<Any>()
      "upsert"->(a[0] as CharacterEntity).also{people[it.id]=it};else->error(m)
    }}
    val worldDao=proxy<WorldDao> { m,a -> when(m){
      "allWorlds"->worlds.values.toList(); "allEntriesAll"->entries.values.toList()
      "enabledEntries"->entries.values.filter{it.worldId==a[0] && it.enabled}
      "statesOf","allStates","allStateHistory","scenesOf"->emptyList<Any>()
      "upsertWorld"->(a[0] as WorldEntity).also{worlds[it.id]=it}
      "upsertEntry"->(a[0] as WorldbookEntryEntity).also{entries[it.id]=it};else->error(m)
    }}
    val memoryDao=proxy<MemoryDao> { m,a -> when(m){
      "all"->memoriesList; "allEvents"->events
      "bySubject"->memoriesList.filter{it.ownerId==a[0] && it.subject==a[1] && it.factClass!="expired"}
      "forConversation"->memoriesList.filter{it.conversationId==null || it.conversationId==a[0]}
      "upsert"->memoriesList.add(a[0] as MemoryEntity);"insertEvent"->events.add(a[0] as MemoryEventEntity);else->error(m)
    }}
    val relationshipDao=proxy<RelationshipDao> { m,a -> when(m){
      "allRelationships"->relations; "allHistory"->changes
      "of"->relations.filter{(a[0]!=null && it.worldId==a[0]) || (a[1]!=null && it.conversationId==a[1])}
      "upsert"->relations.add(a[0] as RelationshipEntity);"insertHistory"->changes.add(a[0] as RelationshipHistoryEntity);else->error(m)
    }}
    private val messages=proxy<MessageDao> {m,a -> when(m){
      "allConversations"->conv;"allMessages"->msgsList;"allVersions"->versions;"allBranches"->branches;"allBranchMessages"->links
      "upsertConversation"->conv.add(a[0] as ConversationEntity);"upsertMessage"->msgsList.add(a[0] as MessageEntity)
      "upsertVersion"->versions.add(a[0] as MessageVersionEntity);"upsertBranch"->branches.add(a[0] as BranchEntity)
      "insertBranchMessage"->links.add(a[0] as BranchMessageEntity);else->error(m)
    }}
    val database get()=this
    fun messageDao()=messages
    val container get()=this
    var persona=""

    fun save():JSONObject = JSONObject(buildBackupJson().toString())
''' + data(240,291) + data(330,416) + '''
        return root
    }
    fun read(root:JSONObject){
''' + data(540,550) + data(585,760) + '''
    }
''' + post(121,197) + r'''
    fun seed(bTime:Long=1){
      people["A"]=CharacterEntity("A","阿芜",null,"N",null,null,null,"只见信封",visibilityJson="{\"unknown\":3}",updatedAt=2)
      people["B"]=CharacterEntity("B","阿芜",null,"S",null,null,null,"已读信",updatedAt=bTime)
      for((w,n) in listOf("N" to "北渡","S" to "南市","E" to "东港")){
        worlds[w]=WorldEntity(w,n)
        entries[w]=WorldbookEntryEntity(w,w,content=n+"常驻",alwaysActive=true)
      }
    }
    fun opening(){
      conv+=ConversationEntity("C","一封信","ROLEPLAY","L",characterIdsJson="[\"A\"]")
      msgsList+=MessageEntity("M","C","A","AGENT")
      versions+=MessageVersionEntity("V","M",people.getValue("A").greeting!!,source="manual",parentVersionId=null)
      branches+=BranchEntity("L","C","主线",null,null,isMain=true)
      links+=BranchMessageEntity("L",1,"M","V",locked=true)
    }
    fun renamed(){ people["A"]=people.getValue("A").copy(name="青禾",worldId="E",updatedAt=4) }
    fun postTurn(from:String){
      MemoryEngine(memoryDao).commitExtracted("C","A",listOf(MemoryEngine.Candidate(from,null,"桥下见面")))
      val rel=JSONArray().put(JSONObject().put("from",from).put("to","用户").put("relType","同路人"))
      check(applyRelationships("C",people.getValue("A").worldId,"A",rel)==1)
    }
    fun prompt(who:String, cid:String="C"):String = RoleplayPromptBuilder(characterDao,worldDao,memoryDao,relationshipDao,
      proxy<KnowledgeDao>{m,_->error(m)},proxy<PromptDao>{m,_->check(m=="allPresets");emptyList<Any>()},personaProvider={persona})
      .buildFor(cid,who,listOf(ChatMessage("user","继续")),knowledgeLimit=0)
      .messages.joinToString("\n"){it.content}
    fun signature():String {
      val m=msgsList.single();val v=versions.single();val l=links.single()
      check(conv.single().activeBranchId==l.branchId && l.versionId==v.id && l.messageId==m.id)
      val row=BranchMessageFullRow(l.position,m.id,v.id,m.speakerType,m.speakerId,v.content,v.metadataJson,m.createdAt,1,l.locked)
      val names=characterDao.all().associate{ it.id to it.name }
      return ConversationExporter.buildMarkdown("一封信",listOf(row),{ sid->names[sid] },0).substringAfter("**").substringBefore("**")
    }
    fun dump(name:String){
      val out=JSONObject()
      for((table,rows) in linkedMapOf("conversations" to conv,"messages" to msgsList,"message_versions" to versions,
          "branches" to branches,"branch_messages" to links,"characters" to people.values,"worlds" to worlds.values,
          "worldbook_entries" to entries.values,"memories" to memoriesList,"memory_events" to events,
          "relationships" to relations,"relationship_history" to changes)){
        val list=JSONArray()
        for(row in rows){
          val o=JSONObject()
          for(f in row.javaClass.declaredFields.filterNot{Modifier.isStatic(it.modifiers)}){
            f.isAccessible=true; o.put(f.name,f.get(row) ?: JSONObject.NULL)
          }
          list.put(o)
        }
        out.put(table,list)
      }
      // Serialization key order is irrelevant; record insertion order explicitly.
      val order=listOf("conversations","messages","message_versions","branches","branch_messages","characters","worlds",
                       "worldbook_entries","memories","memory_events","relationships","relationship_history")
      println("ROWS $name "+order.joinToString(",","{","}"){JSONObject.quote(it)+":"+out.getJSONArray(it)})
    }
  }

  @Test fun sameName(){
    for((t,expected) in listOf(1L to "B",3L to "A")){
      val r=Rig();r.seed(t);r.opening();r.postTurn("阿芜")
      check(r.memoriesList.single().ownerId=="A" && r.relations.single().fromId==expected)
      check("桥下见面" in r.prompt("A") && "桥下见面" !in r.prompt("B"))
      check("$expected → user：同路人" in r.prompt("A"))
      println("CASE B.updatedAt=$t memory=A relationship=$expected")
    }
    val r=Rig();r.seed();r.opening();r.renamed();r.postTurn("阿芜")
    check(r.relations.single().fromId=="B" && r.relations.single().worldId=="E")
    println("CASE old name returned after rename: relationship=B in E")
  }
  @Test fun emptyTarget(){
    val r=Rig();r.seed();r.opening();check(r.signature()=="阿芜")
    r.renamed();r.postTurn("青禾");r.persona="本机甲画像"
    check(r.signature()=="青禾" && "本机甲画像" in r.prompt("A"))
    val json=r.save();check("本机甲画像" !in json.toString())
    json.getJSONArray("characters").getJSONObject(0).put("unknown","new-key")
    val b=Rig();b.read(json);b.dump("empty")
    check(b.signature()=="青禾" && b.versions.single().content=="只见信封")
    check(b.people.getValue("A").greeting==null && !b.links.single().locked)
    check("new-key" !in b.save().toString() && b.people.getValue("A").visibilityJson==r.people.getValue("A").visibilityJson)
    check("本机甲画像" !in b.prompt("A") && "桥下见面" in b.prompt("A"))
    println("CASE empty: byline=青禾 greeting=null lock=false inner=kept outer=lost")
  }
  @Test fun localOnlyConversation(){
    val r=Rig();r.seed();val earlier=r.save();check(earlier.getJSONArray("conversations").length()==0)
    Rig().apply{read(earlier);dump("incoming")}
    r.renamed();r.opening();r.postTurn("青禾");r.persona="乙机留存画像";r.dump("local")
    val before=r.prompt("A");check("东港常驻" in before && "北渡常驻" !in before && r.signature()=="青禾")
    r.read(earlier);r.dump("joined");val after=r.prompt("A")
    check("北渡常驻" in after && "东港常驻" !in after && r.signature()=="阿芜")
    check(r.links.single().locked && r.versions.single().content=="只见信封")
    for(s in listOf(before,after)) for(item in listOf("桥下见面","乙机留存画像","A → user：同路人")) check(item in s)
    check("桥下见面" !in r.prompt("A","D") && "同路人" !in r.prompt("A","D"))
    println("CASE merge zero conversations: 青禾/E -> 阿芜/N; C retains memory, relationship, persona and lock")
  }
}
'''
with dest.open('x', encoding='utf-8') as f:
    f.write(src)
