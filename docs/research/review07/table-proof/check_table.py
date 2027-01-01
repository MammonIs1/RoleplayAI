"""Compare a trusted HEAD with synthetic tables. Never installs or opens a destination."""
import argparse
import json
import os
from pathlib import Path
import shutil
import subprocess
import tempfile
from xml.etree.ElementTree import parse
from zipfile import ZipFile

HERE = Path(__file__).resolve().parent
TEST = 'ai.roleplay.ui.components.rendering.ProofTest'


def require(value, message):
    if not value:
        raise ValueError(message)


def render(root):
    ui = root / 'app/src/main/java/ai/roleplay/ui'
    src = ui / 'components/rendering'
    # The UI itself isn't running here. Invalidate the comparison if its handoffs change.
    for path, anchors in {
        ui / 'chat/ChatScreen.kt': ['if (msg.isUser)', 'Text(msg.content,',
                                    '"chat:${msg.messageId}:${msg.versionId}"', 'msg.content, seed, citationLookup'],
        ui / 'canvas/CanvasScreen.kt': ['val c = current?.content', 'FoldableMarkdown(c, seed = "canvas:'],
        src / 'FoldableMarkdown.kt': ['rememberFoldPage(content, seed)', 'is TableBlock.Ready -> block.table',
                                     'if (!seg.autoCollapse)', 'MarkdownTable(table, Modifier.fillMaxWidth()',
                                     'AnnotatedString(seg.rawText)', 'expandedContent = { MarkdownTable(table,'],
        src / 'MarkdownTable.kt': ['InlineSpans.build(h, linkColor)', 'InlineSpans.build(c, linkColor)',
                                   'maxLines = 2', 'maxLines = 6', 'onLongClick = saveImage', 'val scale = density.density',
                                   'pngAction(table, "表格")', 'exportTableImage(table, scale, style, checkpoint)',
                                   'LocalSaver.savePng(context, "table-'],
        src / 'PngAction.kt': ['key(source, lifecycle)', 'lifecycle.foregroundExport {',
                               'pngGate.run { backgroundPng { check -> export(context, check) } }'],
        src / 'LocalSaver.kt': ['writePng(checkpoint', 'bmp.compress(Bitmap.CompressFormat.PNG, 95, it)',
                                'MediaStore.Downloads.RELATIVE_PATH', 'if (Build.VERSION.SDK_INT >= 29)'],
        src / 'TableImageRenderer.kt': ['wrapTableText(cell,', 'canvas.drawText(line,',
                                       'canvas.drawText(run.text,', 'save(bmp)'],
    }.items():
        code = path.read_text()
        for marker in anchors:
            require(marker in code, (path.name, marker))
    spans = (src / 'InlineSpans.kt').read_text()
    spans = spans[spans.index('object InlineSpans {'):].replace('object InlineSpans', 'private object HexSpans')
    require(spans.count('android.graphics.Color.parseColor') == 1, 'check hex adapter')
    spans = spans.replace('android.graphics.Color.parseColor', 'Rgb.parseColor')
    # Preserve every renderer statement and its drawText arguments; bind graphics to the desktop adapter.
    drawing = (src / 'TableImageRenderer.kt').read_text()
    drawing = drawing[drawing.index('internal fun exportTableImage('):].replace('Color.', 'Rgb.')
    template = (HERE / 'proof.kt').read_text()
    return template.replace('@@RENDER@@', drawing).replace('@@SPANS@@', spans)


def run(root):
    archive = root / 'src.tar'
    subprocess.run(['git', 'archive', '-o', archive, 'HEAD', 'app', 'gradle', 'gradlew',
                    'build.gradle.kts', 'settings.gradle.kts', 'gradle.properties'], check=True)
    subprocess.run(['tar', 'xf', archive], cwd=root, check=True)
    sdk = os.environ.get('ANDROID_HOME', '/root/android-sdk')
    require(Path(sdk).is_dir() and '\n' not in sdk, 'set ANDROID_HOME')
    (root / 'local.properties').write_text('sdk.dir=' + sdk + '\n')
    test = root / 'app/src/test/java/ai/roleplay/ui/components/rendering/ProofTest.kt'
    with test.open('x') as f:
        f.write(render(root))
    # AGP hides desktop APIs even during JVM test compilation. Use only this machine's JDK,
    # only to resolve test type signatures; the runtime image provides the implementations.
    jdk = Path(shutil.which('javac')).resolve().parents[1]
    with ZipFile(jdk / 'jmods/java.desktop.jmod') as jmod, ZipFile(root / 'desktop.jar', 'x') as jar:
        for name in jmod.namelist():
            if name.startswith(('classes/java/awt/', 'classes/javax/imageio/')) and name.endswith('.class'):
                jar.writestr(name.removeprefix('classes/'), jmod.read(name))
    (root / 'desktop.gradle').write_text('''allprojects { plugins.withId("com.android.application") {
        dependencies.add("testCompileOnly", files(rootProject.file("desktop.jar")))
    } }\n''')
    subprocess.run(['./gradlew', '--offline', '-I', 'desktop.gradle', ':app:testDebugUnitTest', '--rerun', '--tests', TEST],
                   cwd=root, check=True)
    suite = parse(root / f'app/build/test-results/testDebugUnitTest/TEST-{TEST}.xml').getroot()
    require([int(suite.get(k)) for k in ('tests', 'failures', 'errors', 'skipped')] == [1, 0, 0, 0], 'missing test')
    return json.loads((root / 'app/proof.json').read_text())


if __name__ == '__main__':
    parser = argparse.ArgumentParser()
    parser.add_argument('--keep', type=Path, help='new temporary build directory')
    parser.add_argument('--stage', action='store_true')
    opts = parser.parse_args()
    print(subprocess.check_output(['git', 'rev-parse', 'HEAD'], text=True).strip(), flush=True)
    if opts.keep:
        opts.keep.mkdir(mode=0o700)
        data = run(opts.keep.resolve())
    else:
        with tempfile.TemporaryDirectory() as tmp:
            data = run(Path(tmp))
    from verify_table import verify
    scene = verify(data)
    if opts.stage:
        subprocess.run(['node', HERE / 'stage.cjs'], input=json.dumps(scene), text=True, check=True)
