# Add features from old project

In this task, 3 projects are relevant:

- A newly developed S3 library [s3-kit](../../s3-kit)
- A Spring Boot application using this *s3-kit* library: [s3-kit-usage](../../s3-kit-usage)
- An old Spring Boot application:  [oms-sample](../../oms-sample)

The task is to identify features covered by project `oms-sample`, that are not part of `s3-kit-usage`.
Then these missing features, should be implemented in `s3-kit-usage` - if necessary also by adapting the `s3-kit` library.
So first provide a feature table of missing features and where they have to be implemented: *s3-kit only* or *both*. 

## Hints

- Read [AGENTS.md](../AGENTS.md) for programming rules
- Spring Boot Integration testing should be done with *TestContainers* and *s3mock*.
- Both the old and new code have also real integration tests - see [src/test/curl](../src/test/curl)
- If test files for integration tests are needed, use those from [src/test/curl/resources](../src/test/curl/resources)

When task is finished, append a summary of the changes to task-001-features.md in a new chapter "Summary of changes".

---

## Summary of changes

### Feature table (missing features of `oms-sample`)

| # | Feature in `oms-sample`                                              | Status in `s3-kit-usage`            | Implemented in                               |
|---|----------------------------------------------------------------------|-------------------------------------|----------------------------------------------|
| 1 | Pre-signed URLs (expiry, Cache-Control override)                     | missing                             | **both** (`s3-kit` and `s3-kit-usage`)       |
| 2 | Path validation (`PATH_REGEX`, no traversal)                         | missing                             | `s3-kit-usage` only                          |
| 3 | Inline download vs. `as-attachment`                                  | always sent as attachment           | `s3-kit-usage` only                          |
| 4 | Download link in upload responses (`fileDownloadUri`)                | missing                             | `s3-kit-usage` only                          |
| 5 | PUT/multipart/streamed upload and download, unknown length, bucket auto-create, HEAD | already covered     | -                                            |
| 6 | `DELETE` returns 404 for a missing object                            | not adopted (S3 delete is idempotent, 204 kept) | -                                |
| 7 | Filesystem storage, async executor, AWS-JS S3-explorer, upload-test page | not adopted (out of scope / client-side only) | -                              |

### `s3-kit` (version 1.3.0-SNAPSHOT)

- New package `com.giraone.s3kit.presign` (exported in `module-info.java`):
  `PreSignedMethod` (`GET`, `PUT`) and `S3PreSignedUrlService`, which signs locally without an S3 call.
  For GET, `cacheControlSeconds > 0` adds `Cache-Control: max-age=n` to the response.
- `S3ClientConfiguration` registers the beans `S3Presigner` (endpoint override, path style) and `S3PreSignedUrlService`.
- New test `S3PreSignedUrlServiceTest` (s3mock): upload/download through the signed URLs without credentials, argument validation.
- README, CHANGELOG and project version updated.

### `s3-kit-usage`

- Uses `s3-kit` 1.3.0-SNAPSHOT.
- New endpoint `GET /s3/pre-signed/{scope}/{objectId}?method=GET|PUT&cache-control-seconds=n`
  returning `{url, method, expiresAt}`; validity configured by `demo.pre-signed-validity` (default 1h).
- `PathValidator`: scopes, object ids and the multipart part names allow only letters, digits, `_`, `.`, `-` and spaces,
  and no `..`; otherwise `400` (`IllegalArgumentException` mapped in `ApiExceptionHandler`).
- `GET /s3/download/...` is inline by default; `?as-attachment=true` adds `Content-Disposition: attachment`.
- `UploadResult` has a new field `downloadUri`.
- Tests: 5 new cases in `S3ControllerIT` (16 in total); new sections in `src/test/curl/run-tests.sh`.
- Bug fix in `src/test/curl/lib.sh`: empty `auth` array under `set -u` failed on macOS bash 3.2.
- README and CHANGELOG updated.

### Differences from the old code

- Only pre-signed GET and PUT are supported; the old pre-signed `POST` is not a real S3 operation.
- Uploads still answer `200` (not `201` with `Location`) to keep existing clients and tests working.

### Verification

- `s3-kit`: `mvn clean install` - 39 tests, 0 failures.
- `s3-kit-usage`: `mvn clean verify` - 16 integration tests, 0 failures.
- `src/test/curl/run-tests.sh` against the running demo and s3mock: 72 passed, 0 failed.

## Costs (Claude Sonnet 5.5 Medium, Auto)

```
Costs:     $0.75
API time: 2m 20s
```
