package thecook.cookbook.api.ingredient

// The author's API: the only Cook types a recipe or ingredient reaches. These annotations mark an ingredient and name
// the part of a file each of its members declares; recipe annotations live in `thecook.cookbook.api.recipe`. Cook
// imports both packages into every unit, so recipes write `@param` and ingredients write `@Section` without an import.

import java.lang.annotation.ElementType
import java.lang.annotation.Retention
import java.lang.annotation.RetentionPolicy
import java.lang.annotation.Target

/** Marks a model class. Cook gives it `directory`, `resource`, `resources` and `current`. */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@interface Ingredient {}
/** The marked section `id` of a shared text file; `comment` names the line comment when the extension does not. */
@Target([ElementType.METHOD, ElementType.FIELD])
@Retention(RetentionPolicy.RUNTIME)
@interface Section {
  String path()
  String id()
  String comment() default ''
}

/**
 * The marked section `id` in one file per map entry: the key is the file's path under `path`, and the value its lines;
 * `comment` names the line comment when the extension does not. With `missing = "fail"`, a file the draft lacks is
 * refused rather than created holding only the section; `"create"` creates it.
 */
@Target([ElementType.METHOD, ElementType.FIELD])
@Retention(RetentionPolicy.RUNTIME)
@interface Sections {
  String path()
  String id()
  String comment() default ''
  String missing() default 'create'
}

/** One key path in a JSON, TOML or YAML document, owned whole. */
@Target([ElementType.METHOD, ElementType.FIELD])
@Retention(RetentionPolicy.RUNTIME)
@interface Key {
  String path()
  String[] segments()
}

/** One owned key per map entry, under the key path `under`; a `List` map key is a deeper path. */
@Target([ElementType.METHOD, ElementType.FIELD])
@Retention(RetentionPolicy.RUNTIME)
@interface Keys {
  String path()
  String[] under() default []
}

/**
 * The whole file; `mode` sets its permissions, such as `0755`, when Cook writes it. The rules in `cookbook/README.md`,
 * under "In an ingredient", say when a difference in permissions alone causes a write.
 */
@Target([ElementType.METHOD, ElementType.FIELD])
@Retention(RetentionPolicy.RUNTIME)
@interface File {
  String path()
  String mode() default ''
}

/** One whole file per map entry, under `path`; `mode` sets the permissions of each, as in `File`. */
@Target([ElementType.METHOD, ElementType.FIELD])
@Retention(RetentionPolicy.RUNTIME)
@interface Files {
  String path()
  String mode() default ''
}

/**
 * One symbolic link per map entry, under `path`, pointing at the value. A file or directory already at a link's path is
 * refused, not replaced; `instead` names where its contents belong, by default the link's target.
 */
@Target([ElementType.METHOD, ElementType.FIELD])
@Retention(RetentionPolicy.RUNTIME)
@interface Links {
  String path()
  String instead() default ''
}

/**
 * Content written only when the file is absent, and never owned. With `existing = "fail"`, cooking the recipe the first
 * time fails when the file already exists, so the file always starts from this content, unless Cook runs with
 * `--force`, which replaces the file, or `--skip`, which keeps it; `"keep"` leaves an existing file. `mode` sets the
 * permissions of the file it writes, such as `0755`, and never of a file it keeps.
 */
@Target([ElementType.METHOD, ElementType.FIELD])
@Retention(RetentionPolicy.RUNTIME)
@interface Seed {
  String path()
  String existing() default 'keep'
  String mode() default ''
}

/** Deletes a file no recipe owns, when the member returns true. */
@Target([ElementType.METHOD, ElementType.FIELD])
@Retention(RetentionPolicy.RUNTIME)
@interface Delete {
  String path()
}
