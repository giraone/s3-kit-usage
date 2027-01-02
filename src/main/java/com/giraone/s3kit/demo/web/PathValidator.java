package com.giraone.s3kit.demo.web;

import com.giraone.s3kit.S3Service;
import com.giraone.s3kit.presign.S3PreSignedPostService;

import java.util.regex.Pattern;

/**
 * Validates scopes and object ids used to build S3 keys. Prevents path traversal ("..") and unusual characters.
 */
public final class PathValidator {

    private static final Pattern VALID_NAME = Pattern.compile("^[a-zA-Z0-9_.-][a-zA-Z0-9_. -]*$");

    private PathValidator() {
    }

    /**
     * Validate, if a name without path (e.g. a scope) is valid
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
     * Validate, if a path (e.g. an object id) is valid. It may consist of several names separated by "/".
     * Empty names are not allowed, so the path cannot start or end with "/".
     * @param kind type of path used in error message
     * @param path the path to be checked
     * @throws IllegalArgumentException if the path is not allowed
     */
    public static String validatePath(final String kind, final String path) {
        return validateSegments(kind, path, path);
    }

    /**
     * Validate, if a path is valid. Extended version, that allows also the wildcard ${filename}.
     * @param kind type of path used in error message
     * @param path the path to be checked
     * @throws IllegalArgumentException if the path is not allowed
     */
    public static String validatePathWithWildcard(final String kind, final String path) {
        return validateSegments(kind, path,
            path == null ? null : path.replace(S3PreSignedPostService.FILENAME_WILDCARD, "x"));
    }

    /**
     * Validate, if the beginning of a path is valid. Other than a path, it may end with "/".
     * @param kind   type of path used in error message
     * @param prefix the prefix to be checked
     * @throws IllegalArgumentException if the prefix is not allowed
     */
    public static String validatePathPrefix(final String kind, final String prefix) {
        return validateSegments(kind, prefix,
            prefix != null && prefix.endsWith(S3Service.PATH_DELIMITER) ? prefix + "x" : prefix);
    }

    private static String validateSegments(final String kind, final String original, final String path) {
        try {
            // limit -1: keep trailing empty names, so that they are rejected
            for (final String name : path == null ? new String[]{null} : path.split(S3Service.PATH_DELIMITER, -1)) {
                validate(kind, name);
            }
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Invalid " + kind + " \"" + original + "\"", e);
        }
        return original;
    }
}
