package thecook

import static org.junit.Assert.assertThrows
import static org.junit.Assume.assumeTrue

import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import thecook.cookbook.Draft

import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.Paths
import java.nio.file.attribute.PosixFilePermission
import java.nio.file.attribute.PosixFilePermissions

class DraftTest {
  @Rule public TemporaryFolder folder = new TemporaryFolder()

  @Test void listsADirectorysEntriesAsTheInvocationLeftThem() {
    def kitchen = folder.newFolder()
    write(kitchen, 'agents/kept.md', 'kept\n')
    write(kitchen, 'agents/gone.md', 'gone\n')
    write(kitchen, 'agents/nested/inner.md', 'inner\n')
    Files.createSymbolicLink(new File(kitchen, 'agents/linked.md').toPath(), Paths.get('kept.md'))
    def draft = new Draft(kitchen)
    draft.delete('agents/gone.md')
    draft.write('agents/added.md', 'added\n')
    draft.write('agents/fresh/deep/file.md', 'deep\n')

    assert draft.entries('agents') == [
      'added.md': 'file',
      fresh: 'directory',
      'kept.md': 'file',
      'linked.md': 'symlink',
      nested: 'directory',
    ]
    def names = draft.entries('agents').keySet()
    assert names as List == ['added.md', 'fresh', 'kept.md', 'linked.md', 'nested']
    assert draft.changes == ['agents/added.md', 'agents/fresh/deep/file.md', 'agents/gone.md']
  }

  @Test void listsNothingForAnAbsentDirectoryOrAFile() {
    def kitchen = folder.newFolder()
    write(kitchen, 'NOTES.md', 'notes\n')
    def draft = new Draft(kitchen)

    assert draft.entries('missing') == [:]
    assert draft.entries('NOTES.md') == [:]
  }

  @Test void listsTheDestinationRoot() {
    def kitchen = folder.newFolder()
    write(kitchen, 'NOTES.md', 'notes\n')
    def draft = new Draft(kitchen)
    draft.write('README.md', 'readme\n')

    assert draft.entries('.') == ['NOTES.md': 'file', 'README.md': 'file']
  }

  @Test void ignoresPermissionsOtherThanTheOwnersExecutableBit() {
    def kitchen = folder.newFolder()
    write(kitchen, 'launch', 'run\n', 'rwxrwxr-x')
    def draft = new Draft(kitchen)
    draft.write('launch', 'run\n', 'rwxr-xr-x')

    assert draft.changes == []
  }

  @Test void setsAMissingOwnersExecutableBit() {
    def kitchen = folder.newFolder()
    def launch = write(kitchen, 'launch', 'run\n', 'rw-r--r--')
    def draft = new Draft(kitchen)
    draft.write('launch', 'run\n', 'rwxr-xr-x')

    assert draft.changes == ['launch']
    draft.commit()
    assert Files.getPosixFilePermissions(launch.toPath()).contains(PosixFilePermission.OWNER_EXECUTE)
  }

  @Test void clearsAnExtraOwnersExecutableBit() {
    def kitchen = folder.newFolder()
    def launch = write(kitchen, 'launch', 'run\n', 'rwxr-xr-x')
    def draft = new Draft(kitchen)
    draft.write('launch', 'run\n', 'rw-r--r--')

    assert draft.changes == ['launch']
    draft.commit()
    assert !Files.getPosixFilePermissions(launch.toPath()).contains(PosixFilePermission.OWNER_EXECUTE)
  }

  @Test void refusesAFileWhoseOwnersExecutableBitChangedSinceThePreview() {
    ['rw-r--r--': 'rwxr--r--', 'rwxr-xr-x': 'rw-r-xr-x'].each { previewed, changed ->
      def kitchen = folder.newFolder()
      def launch = write(kitchen, 'launch', 'old\n', previewed)
      def draft = new Draft(kitchen)
      draft.write('launch', 'new\n')
      permit(launch, changed)

      def failure = assertThrows(IllegalStateException) { draft.commit() }

      assert failure.message == 'Changed since preview: launch'
      assert launch.text == 'old\n'
      assert PosixFilePermissions.toString(Files.getPosixFilePermissions(launch.toPath())) == changed
    }
  }

  @Test void writesAFileWhoseOtherPermissionsChangedSinceThePreview() {
    def kitchen = folder.newFolder()
    def launch = write(kitchen, 'launch', 'old\n', 'rwxr-xr-x')
    def draft = new Draft(kitchen)
    draft.write('launch', 'new\n')
    permit(launch, 'rwxrwxr--')

    draft.commit()

    assert launch.text == 'new\n'
  }

  @Test void refusesAFileReplacedByALinkToItsOwnTextSinceThePreview() {
    def kitchen = folder.newFolder()
    write(kitchen, 'current', 'missing')
    def current = new File(kitchen, 'current').toPath()
    def draft = new Draft(kitchen)
    draft.write('current', 'new\n')
    Files.delete(current)
    Files.createSymbolicLink(current, Paths.get('missing'))

    def failure = assertThrows(IllegalStateException) { draft.commit() }

    assert failure.message == 'Changed since preview: current'
    assert Files.readSymbolicLink(current) == Paths.get('missing')
  }

  @Test void refusesALinkReplacedByAFileHoldingItsTargetSinceThePreview() {
    def kitchen = folder.newFolder()
    def current = new File(kitchen, 'current').toPath()
    Files.createSymbolicLink(current, Paths.get('missing'))
    def draft = new Draft(kitchen)
    draft.write('current', 'new\n')
    Files.delete(current)
    write(kitchen, 'current', 'missing')

    def failure = assertThrows(IllegalStateException) { draft.commit() }

    assert failure.message == 'Changed since preview: current'
    assert Files.isRegularFile(current, LinkOption.NOFOLLOW_LINKS)
    assert current.text == 'missing'
  }

  @Test void refusesALinkRetargetedToDifferentNonUtf8BytesSinceThePreview() {
    def kitchen = folder.newFolder()
    def current = kitchen.toPath().resolve('current')
    rawLink(current, '\\377')
    def draft = new Draft(kitchen)
    assert draft.entries('.') == [current: 'symlink']
    draft.link('current', 'replacement')
    def preview = draft.before('current')

    Files.delete(current)
    rawLink(current, '\\376')
    def changed = Files.readSymbolicLink(current)

    def failure = assertThrows(IllegalStateException) { draft.commit() }

    assert preview.endsWith(' (target bytes could not be displayed)')
    assert failure.message == 'Changed since preview: current'
    assert Files.readSymbolicLink(current) == changed
  }

  @Test void leavesALinkThatAlreadyPointsToAnAccentedTarget() {
    def kitchen = folder.newFolder()
    rawLink(kitchen.toPath().resolve('current'), 'caf\\303\\251')
    def draft = new Draft(kitchen)

    draft.link('current', 'caf\u00e9')

    assert draft.changes == []
  }

  @Test void restoresALinksNonUtf8TargetWhenALaterWriteFails() {
    def kitchen = folder.newFolder()
    def current = kitchen.toPath().resolve('current')
    rawLink(current, '\\377')
    def original = Files.readSymbolicLink(current)
    def draft = new Draft(kitchen)
    draft.link('current', 'replacement')
    draft.link('z', 'a' * 8192)

    assertThrows(IOException) { draft.commit() }

    assert Files.readSymbolicLink(current) == original
  }

  @Test void createsAnAbsentFileAndAnAbsentLink() {
    def kitchen = folder.newFolder()
    def draft = new Draft(kitchen)
    draft.write('NOTES.md', 'notes\n')
    draft.link('linked.md', 'NOTES.md')

    draft.commit()

    assert new File(kitchen, 'NOTES.md').text == 'notes\n'
    assert Files.readSymbolicLink(new File(kitchen, 'linked.md').toPath()) == Paths.get('NOTES.md')
  }

  @Test void turnsAFileIntoALinkAndALinkIntoAFile() {
    def kitchen = folder.newFolder()
    write(kitchen, 'file', 'missing')
    def file = new File(kitchen, 'file').toPath()
    def link = new File(kitchen, 'link').toPath()
    Files.createSymbolicLink(link, Paths.get('missing'))
    def draft = new Draft(kitchen)
    draft.link('file', 'missing')
    draft.write('link', 'missing')

    draft.commit()

    assert Files.readSymbolicLink(file) == Paths.get('missing')
    assert Files.isRegularFile(link, LinkOption.NOFOLLOW_LINKS)
    assert link.text == 'missing'
  }

  private static void write(File kitchen, String path, String text) {
    def file = new File(kitchen, path)
    file.parentFile.mkdirs()
    file.text = text
  }

  private static File write(File kitchen, String path, String text, String mode) {
    write(kitchen, path, text)
    def file = new File(kitchen, path)
    permit(file, mode)
    file
  }

  private static void permit(File file, String mode) {
    Files.setPosixFilePermissions(file.toPath(), PosixFilePermissions.fromString(mode))
  }

  private static void rawLink(Path link, String octal) {
    def process = new ProcessBuilder('sh', '-c',
        'target=$(printf "$1"); ln -s "$target" "$2" && [ "$(readlink "$2")" = "$target" ]',
        'sh', octal, link.toString()).redirectErrorStream(true).start()
    def output = process.inputStream.getText('UTF-8').trim()
    assumeTrue("File system cannot preserve symlink target bytes ${octal}: ${output}", process.waitFor() == 0)
  }
}
