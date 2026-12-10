package com.giraone.s3kit.demo.web;

import java.time.Instant;

/**
 * @param url       the pre-signed URL, usable without credentials
 * @param method    GET or PUT
 * @param expiresAt the instant, when the URL becomes invalid
 */
public record PreSignedResult(String url, String method, Instant expiresAt) {
}
