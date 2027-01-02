# Presigned URL with filename wildcard and conditions

Add support for generating presigned URLs with conditions and `${filename}` to [s3-kit](../../s3-kit). The goal is to support using different filenames and limit the content-length.

If done add a new endpoint `preSignedPostWithWildcard` to `S3Controller.java`.  

Finalize the attempt by
- changing the endpoint to POST, so that all parameters are passed in a JSON object in the HTTP body
- allowing to pass *conditions*

Example for a condition on the `key` (a defined prefix) and `content-length` (a byte range):

```json
{
 "conditions" : [
   ["starts-with", "$key", "uploads/"],
   ["content-length-range", 1, 1000000]
 ]
}
```

Add also integration tests using *TestContainers* to *s3-kit* to prove that an upload using the POST URL works.

---

## Summary of changes

### `s3-kit` (1.3.2-SNAPSHOT)

- `S3PreSignedPostService.createPreSignedPost(bucket, key, contentType, validity[, conditions])`: the key may contain `${filename}`.
  The policy then contains `["starts-with", "$key", <part before the wildcard>]` instead of the exact key.
- New `PreSignedPostCondition` with the records `Equals`, `StartsWith` and `ContentLengthRange`.
- New `S3PreSignedPostPolicyTest` (Testcontainers): several uploads with one POST, `content-length-range`, rejected key outside
  of the prefix, condition on `Content-Type`. It uses `rustfs/rustfs:1.1.0` (new `RustFsTestContainer`), an **exception from the
  convention in `AGENTS.md`**: `adobe/s3mock:5.2.3` stores `${filename}` literally as key and ignores the policy, so it cannot
  prove this feature. All other tests still use s3mock.
- README and CHANGELOG updated.

### `s3-kit-usage`

- New endpoint `POST /s3/pre-signed-post-with-wildcard` (`S3Controller.preSignedPostWithWildcard`) with the JSON body
  `{scope, objectId, contentType, validitySeconds, conditions}`. Only `scope` is required, `objectId` defaults to `${filename}`.
- The property is named `conditions` (the example above contains the typo `conditions:`). Unknown JSON properties are now rejected
  with 400 (`application.yml`), so a typo does not silently create a POST without restrictions.
- `PathValidator.validateExtended` accepts `${filename}` at any position, but no other use of `$`, `{` and `}`.
- 3 new tests in `S3ControllerIT`, 9 new checks in `src/test/curl/run-tests.sh`; README and CHANGELOG updated.

### Limitations

- The key is `{scope}/{objectId}`, so a condition on `$key` must match the scope (`uploads/` needs the scope `uploads`).
- The client can choose any key with the signed prefix and overwrite existing objects there.
- File names with characters not allowed by `PathValidator` can be uploaded, but not downloaded with `/s3/download`.

### Verification

- `s3-kit`: 49 tests, 0 failures.
- `s3-kit-usage`: `mvn verify` - 23 integration tests, 0 failures.
- `src/test/curl/run-tests.sh` against the demo and rustfs 1.1.0: 88 passed, 0 failed.

### Follow-up: rustfs for all Testcontainers tests

The exception described above is obsolete: all Testcontainers tests of `s3-kit` and `s3-kit-usage` now use `rustfs/rustfs:1.1.0`,
because it verifies signatures and policies. The convention in both `AGENTS.md` files was changed accordingly.

- `S3MockTestContainer` replaced by `RustFsTestContainer` in both projects, `S3PreSignedPostPolicyTest` merged into
  `S3PreSignedPostServiceTest`, unused property `s3mock.image.version` removed from the `pom.xml` of `s3-kit`.
- New tests: manipulated pre-signed URLs and POSTs are rejected, real uploads with `${filename}` in `S3ControllerIT`.
- `docker-compose-services-s3mock.yml` and `S3_VERIFIES_SIGNATURE` are kept for manual tests with s3mock.
- Verification with `mvn clean verify`: `s3-kit` 50 tests, `s3-kit-usage` 25 integration tests, 0 failures.

## Costs

`Model Opus 5.6; Reasoning Default; 1.89; 1.4 K input tokens; 33.4K output tokens`
