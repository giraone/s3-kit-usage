package com.giraone.s3kit.demo.web;

import com.giraone.s3kit.presign.PreSignedMethod;
import com.giraone.s3kit.presign.PreSignedPost;
import com.giraone.s3kit.presign.PreSignedPostCondition;
import com.giraone.s3kit.presign.S3PreSignedPostService;
import com.giraone.s3kit.presign.S3PreSignedUrlService;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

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

        if (method == PreSignedMethod.POST) {
            return createPost(bucket, key, validity, contentType, List.of());
        }
        final Instant expiresAt = Instant.now().plus(validity);
        final URI url = preSignedUrlService.createPreSignedUrl(bucket, key, method, validity, cacheControlSeconds);
        return new PreSignedResult(url.toString(), method.name(), expiresAt, null);
    }

    /**
     * @param key         may contain the wildcard ${filename}
     * @param contentType may be null
     * @param conditions  additional conditions of the policy
     */
    public PreSignedResult createPost(
        final String bucket, final String key, final Duration validity, final String contentType,
        final List<PreSignedPostCondition> conditions) {

        final Instant now = Instant.now();
        // validates also the validity, so it must be called before the expiration is calculated
        final PreSignedPost post =
            preSignedPostService.createPreSignedPost(bucket, key, contentType, validity, conditions);
        return new PreSignedResult(
            post.url().toString(), PreSignedMethod.POST.name(), now.plus(validity), post.formFields());
    }
}
