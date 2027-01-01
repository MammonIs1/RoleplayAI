"""Run against an isolated git archive from a trusted checkout, not the installed app."""
import argparse
import json
import os
from pathlib import Path
import subprocess
import tempfile
from xml.etree.ElementTree import parse

HERE = Path(__file__).resolve().parent


def require(ok, what):
    if not ok:
        raise ValueError(what)


def slice_of(text, start, end):
    require(text.count(start) == 1, start)
    offset = text.index(start)
    return text[offset:text.index(end, offset)]


def render(root):
    src = root / 'app/src/main/java/ai/roleplay/ui'
    ui = (src / 'prompt/PromptAndAppearanceScreens.kt').read_text()
    theme = (src / 'theme/Theme.kt').read_text()
    chat = (src / 'chat/ChatScreen.kt').read_text()
    panel = (src / 'chat/ConversationSettingsPanel.kt').read_text()
    drawing = src / 'components/rendering'
    badge = (drawing / 'NativeComponents.kt').read_text()
    inline = (drawing / 'InlineSpans.kt').read_text()
    table = (drawing / 'MarkdownTable.kt').read_text()
    export = (drawing / 'TableImageRenderer.kt').read_text()
    chart = (drawing / 'ChartBlock.kt').read_text()
    # Fail rather than assume that the old drawing branches are still in use.
    for code, anchors in [
        (ui, ['.size(32.dp)', 'if (accentIdx == i) 3.dp else 1.dp', 'selected = mode == key',
              'selected = TableStyleController.style.headerStyle == i', '"浅灰底", "强调浅底", "无底色"']),
        (chat, ['tonalElevation = 2.dp', '仅随下一条新消息发送，不用于重试或备用模型',
                'labelSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f)',
                'contentColor = MaterialTheme.colorScheme.onPrimary', 'contentColor = Color.White',
                'MaterialTheme.colorScheme.primary.copy(alpha = 0.10f)', 'RLayout.avatar24, dotColor']),
        (panel, ['tonalElevation = 6.dp', 'if (currentModelId == opt.id) "●" else "○"',
                 'if (currentModelId == opt.id) MaterialTheme.colorScheme.primary']),
        (theme, ['isAppearanceLightStatusBars = !darkTheme', 'isAppearanceLightNavigationBars = !darkTheme']),
        (badge, ['if (error) scheme.error else scheme.primary', 'color = fg.copy(alpha = 0.12f)']),
        (table, ['val linkColor = scheme.primary', 'InlineSpans.build(c, linkColor)',
                 'val headerBg = TableStyleController.headerBackground(scheme.surfaceVariant, scheme.primaryContainer)']),
        (export, ['if (style.headerStyle == 1) "#E8E3FF" else "#F5F5F5"', 'if (ri == 0 && style.headerStyle != 2)',
                  'listOf(table.headers) + table.rows', 'wrapTableText(cell,', 'canvas.drawText(line,']),
        (chart, ['background(palette[i % palette.size])', 'val c = palette[si % palette.size]',
                 'scheme.surfaceVariant.copy(alpha = 0.25f)', 'drawPath(path, color = c, style = Stroke(width = 2.dp.toPx()))',
                 'drawCircle(color = c, center = pt, radius = 3.dp.toPx())'])]:
        for anchor in anchors:
            require(anchor in code, anchor)
    require(table.count('headerBg') == 1 and '.background(' not in table and 'headerStyle' not in table,
            'review actual table background')
    # Only the literal adapter changes; also compare to production spans for inputs with no Android color call.
    spans = inline[inline.index('object InlineSpans {'):].replace('object InlineSpans', 'private object WithHex')
    names = slice_of(badge, '    return when (name?.lowercase()) {', '\n}\n\nprivate fun weightOf')
    palette = slice_of(chart, '    return listOf(\n        scheme.primary,', '\n}\n')
    index = slice_of(ui, 'ThemeController.ACCENTS.indexOfFirst', ' }) }') + ' }'
    click = slice_of(ui, 'accentIdx = i\n', '\n                                    }')
    mode = slice_of(ui, 'mode = key; ThemeController.setMode', ' },')
    header = slice_of(ui, 'TableStyleController.set(context) { it.copy(headerStyle', ' },')
    paper = slice_of(export, 'if (style.headerStyle == 1)', ') }')
    parts = {
        'SCHEMES': slice_of(theme, 'private val DarkScheme =', '/**'),
        'THEME': slice_of(theme, '    val darkTheme = darkThemeOverride', '    // P1-39'),
        'SEMANTIC': names.replace('MaterialTheme.colorScheme', 'scheme').replace('android.graphics.Color.parseColor', 'hexLiteral'),
        'SPANS': spans.replace('android.graphics.Color.parseColor', 'hexLiteral'),
        'CHART': palette, 'INDEX': index, 'CLICK': click, 'MODE': mode, 'HEADER': header, 'PAPER': paper,
    }
    result = (HERE / 'gold.kt').read_text()
    for k, value in parts.items():
        require(result.count('@@' + k + '@@') == 1, k)
        result = result.replace('@@' + k + '@@', value)
    require('@@' not in result, 'incomplete template')
    return result


def capture(root):
    archive = root / 'source.tar'
    subprocess.run(['git', 'archive', '-o', archive, 'HEAD', 'app', 'gradle', 'gradlew',
                    'build.gradle.kts', 'settings.gradle.kts', 'gradle.properties'], check=True)
    subprocess.run(['tar', 'xf', archive], cwd=root, check=True)
    sdk = os.environ.get('ANDROID_HOME', '/root/android-sdk')
    require(Path(sdk).is_dir() and '\n' not in sdk, 'set ANDROID_HOME')
    (root / 'local.properties').write_text('sdk.dir=' + sdk + '\n')
    test = root / 'app/src/test/java/ai/roleplay/ui/theme/GoldTest.kt'
    test.parent.mkdir(parents=True, exist_ok=True)
    with test.open('x') as out:
        out.write(render(root))
    # Permit the mockable ContextWrapper constructor only in this disposable test build.
    (root / 'pocket.gradle').write_text('''allprojects { plugins.withId("com.android.application") {
        android.testOptions.unitTests.returnDefaultValues = true
    } }\n''')
    # gold.json is outside the default Test outputs; a cached XML report alone is not a measurement.
    cmd = ['./gradlew', '--offline', '-I', 'pocket.gradle', ':app:testDebugUnitTest', '--rerun',
           '--tests', 'ai.roleplay.ui.theme.GoldTest']
    subprocess.run(cmd, cwd=root, check=True)
    report = root / 'app/build/test-results/testDebugUnitTest/TEST-ai.roleplay.ui.theme.GoldTest.xml'
    suite = parse(report).getroot()
    require([int(suite.get(k)) for k in ('tests', 'failures', 'errors', 'skipped')] == [1, 0, 0, 0], 'test not run')
    return json.loads((root / 'app/gold.json').read_text())


if __name__ == '__main__':
    cli = argparse.ArgumentParser()
    cli.add_argument('--stage', action='store_true')
    cli.add_argument('--keep', type=Path, help='new empty destination for the disposable build')
    opt = cli.parse_args()
    print(subprocess.check_output(['git', 'rev-parse', 'HEAD'], text=True).strip(), flush=True)
    if opt.keep:
        opt.keep.mkdir(mode=0o700)
        records = capture(opt.keep.resolve())
    else:
        with tempfile.TemporaryDirectory() as d:
            records = capture(Path(d))
    from verify_gold import verify
    scenes = verify(records)
    if opt.stage:
        subprocess.run(['node', HERE / 'stage.cjs'], input=json.dumps(scenes), text=True, check=True)
