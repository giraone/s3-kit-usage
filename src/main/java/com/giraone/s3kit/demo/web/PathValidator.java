package com.giraone.s3kit.demo.web;

import java.util.regex.Pattern;

/**
 * Validates scopes and object ids used to build S3 keys. Prevents path traversal ("..") and unusual characters.
 */
public final class PathValidator {

    private static final Pattern VALID_NAME = Pattern.compile("^[a-zA-Z0-9_.-][a-zA-Z0-9_. -]*$");
    private static final Pattern VALID_NAME_EXTENDED = Pattern.compile("^[$a-zA-Z0-9_.-][{}a-zA-Z0-9_. -]*$");

    private PathValidator() {
    }

    /**
     * Validate, if a name (e.g. S3 key) is valid
     * @param kind type of name used in error message
     * @param name the name to be checked
     * @throws IllegalArgumentException if the name is not allowed
     */
    public static String validate(final String kind, final String name) {
        if (name == null || !VALID_NAME.matcher(name).matches() || name.equals(".") || name.contains("..")) {
            throw new IllegalArgumentException("Invalid " + kind + " \"" + name + "\"");
        }
        return name;
    }

    /**
     * Validate, if a name (e.g. S3 key) is valid. Extended version, that allows wildcards like ${filename}.
     * @param kind type of name used in error message
     * @param name the name to be checked
     * @throws IllegalArgumentException if the name is not allowed
     */
    public static String validateExtended(final String kind, final String name) {
        if (name == null || !VALID_NAME_EXTENDED.matcher(name).matches() || name.equals(".") || name.contains("..")) {
            throw new IllegalArgumentException("Invalid " + kind + " \"" + name + "\"");
        }
        return name;
    }
}
