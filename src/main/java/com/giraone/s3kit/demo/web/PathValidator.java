package com.giraone.s3kit.demo.web;

import java.util.regex.Pattern;

/**
 * Validates scopes and object ids used to build S3 keys. Prevents path traversal ("..") and unusual characters.
 */
public final class PathValidator {

    private static final Pattern VALID_NAME = Pattern.compile("^[a-zA-Z0-9_.-][a-zA-Z0-9_. -]*$");

    private PathValidator() {
    }

    /**
     * @throws IllegalArgumentException if the name is not allowed
     */
    public static String validate(final String kind, final String name) {
        if (name == null || !VALID_NAME.matcher(name).matches() || name.equals(".") || name.equals("..")
            || name.contains("..")) {
            throw new IllegalArgumentException("Invalid " + kind + " \"" + name + "\"");
        }
        return name;
    }
}
