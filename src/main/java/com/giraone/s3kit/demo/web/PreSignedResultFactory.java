package com.giraone.s3kit.demo.web;

import com.giraone.s3kit.presign.PreSignedMethod;
import com.giraone.s3kit.presign.PreSignedPost;
import com.giraone.s3kit.presign.S3PreSignedPostService;
import com.giraone.s3kit.presign.S3PreSignedUrlService;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.time.Duration;
import java.time.Instant;

/**
 * Creates the pre-signed URL (GET, PUT) or the pre-signed form (POST) for an object.
 */
@Component
public class PreSignedResultFactory {

    private final S3PreSignedUrlService preSignedUrlService;
    private final S3PreSignedPostService preSignedPostService;

    public PreSignedResultFactory(
        final S3PreSignedUrlService preSignedUrlService, final S3PreSignedPostService preSignedPostService) {
        this.preSignedUrlService = preSignedUrlService;
        this.preSignedPostService = preSignedPostService;
    }

    /**
     * @param cacheControlSeconds used for GET only
     * @param contentType         used for POST only, may be null
     */
    public PreSignedResult create(
        final String bucket, final String key, final PreSignedMethod method, final Duration validity,
        final int cacheControlSeconds, final String contentType) {

        final Instant expiresAt = Instant.now().plus(validity);
        if (method == PreSignedMethod.POST) {
            final PreSignedPost post = preSignedPostService.createPreSignedPost(bucket, key, contentType, validity);
            return new PreSignedResult(post.url().toString(), method.name(), expiresAt, post.formFields());
        }
        final URI url = preSignedUrlService.createPreSignedUrl(bucket, key, method, validity, cacheControlSeconds);
        return new PreSignedResult(url.toString(), method.name(), expiresAt, null);
    }
}
