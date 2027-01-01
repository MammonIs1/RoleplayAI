"""Design control, never called by the app. No files opened for writing, no provider or VM."""
from contextlib import closing
import json
from pathlib import Path
import sqlite3

from oracle import require
from store import seed, snapshot


def try_once(db, envelope, fields, sql, allowed=True):
    """Design only. Assume a trusted, unexpired in-memory envelope for this one sealed attempt."""
    if not envelope or not allowed:
        return 'unavailable'
    pin, original, entry = envelope
    db.execute('BEGIN IMMEDIATE')
    try:
        def same(query, args, ref):
            return [dict(r) for r in db.execute(query, args)] == [ref]

        if not (same('SELECT * FROM branch_messages WHERE branchId=? AND position=? AND deleted=0',
                     (pin['branchId'], pin['position']), pin) and
                same('SELECT * FROM message_versions WHERE id=?', (pin['versionId'],), original)):
            return 'changed'
        seen = [dict(r) for r in db.execute('SELECT * FROM generation_stats WHERE id=? OR messageId=?',
                                           (entry['id'], entry['messageId']))]
        if seen:
            return 'already' if seen == [entry] else 'conflict'
        db.execute(sql.replace('INSERT OR REPLACE INTO', 'INSERT INTO'), [entry[k] for k in fields])
        require(same('SELECT * FROM generation_stats WHERE id=?', (entry['id'],), entry), 'bad readback')
        db.commit()
        return 'recorded'
    except sqlite3.IntegrityError:
        return 'refused'
    finally:
        if db.in_transaction:
            db.rollback()


def verify_local(rows):
    # Compare the exact bindings at the failed statement with what can be read after reopening.
    def record(name):
        row = rows[name]
        insert = next(t for t in row['trace'] if t[:2] == ['insert', 'generation_stats'])
        return row['writes'][0]['after'], insert[2], insert[3]

    def projection(name):
        graph, entry, _ = record(name)
        v, = [v for v in graph['message_versions'] if v['messageId'] == entry['messageId']]
        m = json.loads(v['metadataJson'])['stats']
        require(not (m.keys() & {'promptTokens', 'totalTokens', 'providerId', 'modelConfigId'}), name)
        return (v['content'], v['modelConfigId'], m['completionTokens'], m['tokensFromApi'])

    require(projection('leave') == projection('usage-alt') and
            [record(k)[1]['totalTokens'] for k in ('leave', 'usage-alt')] == [18, 88], 'cannot infer total')
    require(projection('usage-part')[-1] and not projection('usage-none')[-1] and
            projection('usage-part')[:-1] == projection('usage-none')[:-1], 'per-field provenance')
    fields_of_interest = ('promptTokens', 'completionTokens', 'totalTokens')
    require(projection('usage-part-ok') == projection('usage-output-ok') and
            all(record('usage-part-ok')[1][k] == record('usage-output-ok')[1][k] for k in fields_of_interest),
            'reported vs estimated output')

    path = Path(__file__).resolve().parents[4] / 'app/schemas/ai.roleplay.data.db.AppDatabase/14.json'
    schema = json.loads(path.read_text())['database']
    tables = [t['tableName'] for t in schema['entities']]
    require(schema['version'] == 14 and len(tables) == 31, 'schema')
    # The actual app does not have this retained copy. Do not reconstruct or persist an envelope from history.
    for name, initial in [('leave', 0), ('unknown-close', 1)]:
        graph, entry, sql = record(name)
        fields = [k.strip('`') for k in sql.split('(', 1)[1].split(')', 1)[0].split(',')]
        require(set(fields) == set(entry) and sql.startswith('INSERT OR REPLACE INTO `generation_stats`'), name)
        with closing(sqlite3.connect(':memory:', isolation_level=None)) as db:
            db.row_factory = sqlite3.Row
            db.execute('PRAGMA foreign_keys=ON')
            for table in schema['entities']:
                for obj in [table, *table.get('indices', [])]:
                    db.execute(obj['createSql'].replace('${TABLE_NAME}', table['tableName']))
            db.execute('PRAGMA defer_foreign_keys=ON')
            seed(db, graph)
            require(snapshot(db, tables) == graph and len(graph.get('generation_stats', [])) == initial, name)
            pin, = [p for p in graph['branch_messages'] if p['messageId'] == entry['messageId']]
            v, = [v for v in graph['message_versions'] if v['id'] == pin['versionId']]
            exact = pin, v, entry
            require(try_once(db, None, fields, sql) == 'unavailable' and
                    try_once(db, exact, fields, sql, allowed=False) == 'unavailable' and
                    try_once(db, (pin, dict(v, content='别稿'), entry), fields, sql) == 'changed', name)
            if not initial:
                db.execute("""CREATE TEMP TRIGGER block BEFORE INSERT ON generation_stats
                              BEGIN SELECT RAISE(ABORT, 'still unavailable'); END""")
                require(try_once(db, exact, fields, sql) == 'refused', name)
                db.execute('DROP TRIGGER block')
            require(snapshot(db, tables) == graph, name)
            require(try_once(db, exact, fields, sql) == ('already' if initial else 'recorded'), name)
            clean = snapshot(db, tables)
            require(clean == dict(graph, generation_stats=[entry]), name)
            require(try_once(db, exact, fields, sql) == 'already' and
                    try_once(db, (pin, v, dict(entry, totalTokens=0)), fields, sql) == 'conflict' and
                    snapshot(db, tables) == clean, name)
            # Recreate the baseline before running the unguarded controls, independently of the design.
            if not initial:
                db.execute('DELETE FROM generation_stats WHERE id=?', (entry['id'],))
            require(snapshot(db, tables) == graph, name)
            for copy in (entry, entry, dict(entry, id='different-attempt-id')):
                db.execute(sql, [copy[k] for k in fields])
                after = snapshot(db, tables)
                stats = after.pop('generation_stats')
                require(after == {k: v for k, v in graph.items() if k != 'generation_stats'}, 'non-stat mutation')
                require(len(stats) == (1 if copy is entry else 2) and entry in stats and copy in stats, name)
            # Negative control: keeping the ID but changing a binding silently replaces the original row.
            bad = dict(entry, totalTokens=0)
            db.execute(sql, [bad[k] for k in fields])
            stats = snapshot(db, tables)['generation_stats']
            require(len(stats) == 2 and bad in stats and entry not in stats, 'same ID is not a conflict check')
    print('v14 guarded: 1 recorded, 3 already, 2 conflicts, 2 changed, 4 unavailable, 1 refused')
    print('v14 unguarded: same payload twice -> 1 row; new id -> 2; same id changed total -> replaced')
