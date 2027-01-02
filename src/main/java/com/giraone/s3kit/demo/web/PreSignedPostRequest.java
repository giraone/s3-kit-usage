package com.giraone.s3kit.demo.web;

import java.util.List;

/**
 * Request body for a pre-signed POST with wildcard and conditions.
 *
 * @param scope           the scope (and thereby the bucket); required
 * @param objectId        the object id, may contain subfolders ("a/b.txt") and the wildcard ${filename}, which is also the default
 * @param contentType     the content type, the client has to use; optional
 * @param validitySeconds the validity; default is the configured validity
 * @param conditions      additional policy conditions in the notation of AWS, e.g.
 *                        ["starts-with", "$key", "uploads/"] or ["content-length-range", 1, 1000000]; optional
 */
public record PreSignedPostRequest(
    String scope, String objectId, String contentType, Long validitySeconds, List<Object> conditions) {
}
