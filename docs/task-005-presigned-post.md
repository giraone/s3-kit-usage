# Presigned URLs using POST method

Add support for generating presigned URLs using POST method to [s3-kit](../../s3-kit).
Add also integration tests using *TestContainers* to *s3-kit* to prove that an upload using the POST URL works.
Then add a new curl integration test to [src/test/curl/run-tests.sh](../src/test/curl/run-tests.sh) in this project to test endpoint `/pre-signed/{scope}/{objectId}` for method POST.

---

## Summary of changes

With POST a URL alone is not sufficient: S3 expects a `multipart/form-data` form with a signed policy. So the result
consists of the bucket URL **and** form fields, which the client sends unchanged, followed by the content in the field `file`.

### `s3-kit` (1.3.1-SNAPSHOT)

- New `S3PreSignedPostService.createPreSignedPost(bucket, key, contentType, validity)` returning `PreSignedPost(url, formFields)`.
  The AWS SDK for Java (2.61.10) has no presigner for POST, so policy and signature (AWS Signature V4) are created in this class.
  Bucket, key and (if given) content type are fixed by the policy. Registered as bean in `S3ClientConfiguration`.
- `PreSignedMethod` has the new value `POST`; `S3PreSignedUrlService` rejects it with a hint to the new service.
- New `S3PreSignedPostServiceTest` (Testcontainers, s3mock): form upload without credentials, argument validation. As s3mock does
  not verify signatures, policy and signature are also compared with independently calculated values.
- README and CHANGELOG updated.

### `s3-kit-usage`

- `GET /s3/pre-signed/{scope}/{objectId}?method=POST[&content-type=...]` returns `{url, method, expiresAt, formFields}`.
  The response for GET and PUT is unchanged.
- New test in `S3ControllerIT`, new checks in `src/test/curl/run-tests.sh` (upload, download, rejection of a manipulated key)
  and new helper `json_string` in `lib.sh`. With s3mock the rejection check must be disabled: `S3_VERIFIES_SIGNATURE=false`.
- README and CHANGELOG updated.

### Limitations

- The policy does not limit the upload size (`content-length-range`).

### Verification

- `s3-kit`: `mvn clean install` - 43 tests, 0 failures.
- `s3-kit-usage`: `mvn clean verify` - 17 integration tests, 0 failures.
- `src/test/curl/run-tests.sh` against the running demo and rustfs 1.1.0: 79 passed, 0 failed.

---

## Costs

`Model Opus 5.6; Reasoning Default; 0.98$; 1.3K input tokens; 21.8K output tokens`
