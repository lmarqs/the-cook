package thecook.cookbook

import thecook.filesystem.AtomicFiles
import thecook.filesystem.Repository
import thecook.formats.Document

import java.nio.file.Files
import java.nio.file.InvalidPathException
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermission
import java.nio.file.attribute.PosixFilePermissions

/**
 * The kitchen as the recipes of one invocation leave it, held in memory. Recipes read and write it in order, so
 * each one sees what the ones before it wrote; nothing reaches the disk until `commit`.
 */
final class Draft {
  private static final String DEFAULT_MODE = 'rw-r--r--'

  private final Repository repository
  private final AtomicFiles files = new AtomicFiles()
  private final Map<String, Map> before = [:]
  private final Map<String, Map> after = [:]

  Draft(File kitchen) {
    repository = new Repository(kitchen)
  }

  /** The file's text, or a link's target, as the invocation left it so far; `null` when absent. */
  String read(String path) {
    state(path).content?.toString()
  }

  /** The target of the symbolic link at `path` as the invocation left it so far; `null` when `path` is not a link. */
  String linkTarget(String path) {
    def current = state(path)
    current.kind == 'symlink' ? current.content.toString() : null
  }

  /** `file`, `symlink` or `directory` as the invocation left `path` so far; `null` when absent. */
  String kind(String path) {
    if (!after.containsKey(path) &&
        Files.isDirectory(repository.target(path).toPath(), LinkOption.NOFOLLOW_LINKS)) {
      return 'directory'
    }

    state(path).kind
  }

  /**
   * The entries directly under the directory `path`, by name in name order, each with its kind, `file`, `symlink` or
   * `directory`, as the invocation left them so far; empty when `path` holds none.
   */
  Map<String, String> entries(String path) {
    def prefix = path in ['', '.'] ? '' : "${path}/"
    Map<String, String> found = new TreeMap<>()
    def directory = prefix ? repository.target(path) : repository.directory

    if (Files.isDirectory(directory.toPath(), LinkOption.NOFOLLOW_LINKS)) {
      directory.list()?.each { found[it] = kind("${prefix}${it}") }
    }

    after.each { written, state ->
      if (!written.startsWith(prefix)) {
        return
      }

      def parts = written.substring(prefix.length()).tokenize('/')

      if (parts.size() == 1) {
        found[parts[0]] = state.kind
      } else if (state.exists) {
        found[parts[0]] = 'directory'
      }
    }

    found.findAll { name, kind -> kind } as Map<String, String>
  }

  /**
   * Writes `content` to `path`; `mode` replaces the file's permissions, which otherwise stay as they are. A `mode` that
   * differs from the disk only in bits other than the owner's executable bit is not a change by itself.
   */
  void write(String path, String content, String mode = null) {
    def current = state(path)
    after[path] = [exists: true, content: content, kind: 'file',
      mode: mode ?: (current.kind == 'file' ? current.mode : null) ?: DEFAULT_MODE]
  }

  /** Writes `document` to `path`, or deletes `path` when the document is empty. */
  void replace(String path, Document document) {
    if (document.empty) {
      delete(path)
    } else {
      write(path, document.text)
    }
  }

  /** Makes `path` a symbolic link to `target`. */
  void link(String path, String target) {
    state(path)
    after[path] = [exists: true, content: Path.of(target), kind: 'symlink', mode: null]
  }

  /** Deletes `path` when it exists. */
  void delete(String path) {
    state(path)
    after[path] = [exists: false, content: null, kind: null, mode: null]
  }

  /** The paths whose content, kind or owner's executable bit differ from the disk, in path order. */
  List<String> getChanges() {
    after.keySet()
        .findAll { changed(it) }
        .sort()
  }

  /** The text of `path` on the disk, or `symbolic link to <target>` for a link; `null` when absent. */
  String before(String path) {
    shown(before[path])
  }

  /** The text of `path` as the draft leaves it, or `symbolic link to <target>` for a link; `null` when absent. */
  String after(String path) {
    shown(state(path))
  }

  /**
   * What happens to a changed `path`:`create` when it is absent from the disk, `delete` when the draft removes it,
   * else `update`.
   */
  String action(String path) {
    if (!before[path].exists) {
      return 'create'
    }

    after[path].exists ? 'update' : 'delete'
  }

  /**
   * Writes the changes to the disk, after checking that no path's content, kind or owner's executable bit changed
   * since the draft read it. On a failed write, the changes already made are undone.
   */
  void commit() {
    def paths = changes

    if (!paths) {
      return
    }

    paths.each { path ->
      if (differ(before[path], onDisk(path))) {
        throw new IllegalStateException("Changed since preview: ${path}")
      }
    }
    List<String> written = []

    try {
      paths.each { path ->
        written.add(path)
        put(path, after[path])
      }
    } catch (Exception failure) {
      written.reverseEach { put(it, before[it]) }
      throw failure
    }
  }

  private Map state(String path) {
    if (!before.containsKey(path)) {
      before[path] = onDisk(path)
    }

    after[path] ?: before[path]
  }

  private Map onDisk(String path) {
    repository.snapshot(repository.target(path))
  }

  private static String shown(Map state) {
    if (state.kind != 'symlink') {
      return state.content
    }

    Path target = state.content
    def text = target.toString()
    def lossy = text.contains('\uFFFD') && losesTargetBytes(target, text)
    "symbolic link to ${text}${lossy ? ' (target bytes could not be displayed)' : ''}"
  }

  private static boolean losesTargetBytes(Path target, String text) {
    try {
      target != Path.of(text)
    } catch (InvalidPathException ignored) {
      true
    }
  }

  private boolean changed(String path) {
    differ(before[path], after[path])
  }

  private static boolean differ(Map was, Map now) {
    was.exists != now.exists || was.kind != now.kind || !sameContent(was.content, now.content) ||
        executableChanged(was.mode, now.mode)
  }

  // Java on macOS decomposes the accents of a path made from text but not of a link's target read from the disk, so
  // equal text settles it, unless the text holds U+FFFD, which may stand for bytes that were lost.
  private static boolean sameContent(Object was, Object now) {
    was == now || was instanceof Path && was.toString() == now.toString() && !was.toString().contains('\uFFFD')
  }

  // Git records only the owner's executable bit; the umask of each clone decides the others. A mode is null for a
  // link, an absent file, and on a file system without POSIX permissions, where no write could settle a difference.
  private static boolean executableChanged(String was, String now) {
    was && now && ownerExecutes(was) != ownerExecutes(now)
  }

  private static boolean ownerExecutes(String mode) {
    PosixFilePermissions.fromString(mode).contains(PosixFilePermission.OWNER_EXECUTE)
  }

  private void put(String path, Map state) {
    if (state.kind == 'symlink') {
      files.link(repository.target(path), state.content)
    } else {
      // A link at the path is replaced, not followed.
      files.write(repository.target(path), state.exists ? state.content : null, state.mode)
    }

    if (!state.exists) {
      def parent = repository.target(path).parentFile

      while (parent != repository.directory && parent.list()?.length == 0) {
        parent.delete()
        parent = parent.parentFile
      }
    }
  }
}
