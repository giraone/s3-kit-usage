package com.giraone.s3kit.demo.web;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.Instant;
import java.util.Map;

/**
 * @param url        the pre-signed URL, usable without credentials
 * @param method     GET, PUT or POST
 * @param expiresAt  the instant, when the URL becomes invalid
 * @param formFields for POST only: the form fields to be sent before the "file" field
 */
public record PreSignedResult(
    String url, String method, Instant expiresAt,
    @JsonInclude(JsonInclude.Include.NON_NULL) Map<String, String> formFields) {
}
