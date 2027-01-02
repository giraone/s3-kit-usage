package com.giraone.s3kit.demo.web;

import com.giraone.s3kit.S3Service;
import com.giraone.s3kit.demo.config.ApplicationProperties;
import com.giraone.s3kit.demo.service.BucketResolver;
import com.giraone.s3kit.presign.PreSignedMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Generates many pre-signed URLs with one call, e.g. to measure the performance of the generation.
 */
@RestController
@RequestMapping("/s3")
public class PreSignedBatchController {

    /** Response header with the time spent for the generation only (without JSON serialization and transfer). */
    public static final String GENERATION_TIME_HEADER = "generation-time-in-ms";

    private static final int MAX_COUNT = 10_000;
    private static final long MAX_VALIDITY_SECONDS = Duration.ofDays(7).toSeconds();

    private final BucketResolver bucketResolver;
    private final PreSignedResultFactory preSignedResultFactory;
    private final ApplicationProperties applicationProperties;

    public PreSignedBatchController(
        final BucketResolver bucketResolver, final PreSignedResultFactory preSignedResultFactory,
        final ApplicationProperties applicationProperties) {
        this.bucketResolver = bucketResolver;
        this.preSignedResultFactory = preSignedResultFactory;
        this.applicationProperties = applicationProperties;
    }

    /**
     * Creates n pre-signed URLs for the objects "{scope}/{prefix}1" to "{scope}/{prefix}n".
     *
     * @param validitySeconds     default is the configured validity
     * @param cacheControlSeconds used for GET only
     * @param contentType         used for POST only
     */
    @GetMapping("/pre-signed-batch")
    public ResponseEntity<List<PreSignedResult>> preSignedBatch(
        @RequestParam(defaultValue = "100") final int n,
        @RequestParam(defaultValue = "PUT") final PreSignedMethod method,
        @RequestParam(defaultValue = "batch") final String scope,
        @RequestParam(defaultValue = "object-") final String prefix,
        @RequestParam(name = "validity-seconds", required = false) final Long validitySeconds,
        @RequestParam(name = "cache-control-seconds", defaultValue = "0") final int cacheControlSeconds,
        @RequestParam(name = "content-type", required = false) final String contentType) {

        if (n < 1 || n > MAX_COUNT) {
            throw new IllegalArgumentException("n must be between 1 and " + MAX_COUNT);
        }
        if (validitySeconds != null && (validitySeconds < 1 || validitySeconds > MAX_VALIDITY_SECONDS)) {
            throw new IllegalArgumentException("validity-seconds must be between 1 and " + MAX_VALIDITY_SECONDS);
        }
        final Duration validity = validitySeconds != null
            ? Duration.ofSeconds(validitySeconds) : applicationProperties.preSignedValidity();
        final String bucket = bucketResolver.resolveBucket(PathValidator.validate("scope", scope));
        final String keyPrefix = scope + S3Service.PATH_DELIMITER + PathValidator.validatePathPrefix("prefix", prefix);

        final List<PreSignedResult> results = new ArrayList<>(n);
        final long start = System.nanoTime();
        for (int i = 1; i <= n; i++) {
            results.add(preSignedResultFactory.create(
                bucket, keyPrefix + i, method, validity, cacheControlSeconds, contentType));
        }
        final double millis = (System.nanoTime() - start) / 1_000_000.0;
        return ResponseEntity.ok()
            .header(GENERATION_TIME_HEADER, String.format(Locale.ROOT, "%.3f", millis))
            .body(results);
    }
}
