package io.github.lmarqs.cookbook.agents

/**
 * Renders flat or key-path settings maps as pretty-printed JSON, one object member or array item per line, matching
 * how Cook formats keys in `settings.json`.
 */
class SettingsJson {
  /**
   * Renders `keys`, whose map keys are top-level names or two-element `[section, key]` paths, as JSON ending in a
   * newline.
   */
  static String render(Map<Object, Object> keys) {
    json(nested(keys), '') + '\n'
  }

  private static Map nested(Map<Object, Object> keys) {
    keys.inject([:]) { Map tree, key, value ->
      if (key instanceof List) {
        Map table = tree[key[0]] ?: (tree[key[0]] = [:])
        table[key[1]] = value
      } else {
        tree[key] = value
      }

      tree
    }
  }

  private static String json(Object value, String indent) {
    def inner = indent + '  '

    if (value instanceof Map && value) {
      return '{\n' + value.collect { key, item ->
        inner + JsonOutput.toJson(key.toString()) + ': ' + json(item, inner)
      }.join(',\n') + '\n' + indent + '}'
    }

    if (value instanceof List && value) {
      return '[\n' + value.collect { inner + json(it, inner) }.join(',\n') + '\n' + indent + ']'
    }

    JsonOutput.toJson(value)
  }
}
