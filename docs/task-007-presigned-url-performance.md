# Build a performance tests for presigned URL generation

Add controller class for a new endpoint and to the Spring Boot application, that generates n presigned URLs for uploading.

It should return the n URLs in a JSON array and the total time spend for the generation in a HTTP response header `generation-time-in-ms`.

The endpoint itself is a GET endpoint and should offer all possible variants (method, ...) by query parameters with reasonable defaults.

Then add a script `src/test/curl/presign.sh` and run a performance test for generating 100 presigned URLs for PUT using the script.

---

## Summary of changes

- New `PreSignedBatchController` with `GET /s3/pre-signed-batch`. It returns a JSON array with the same elements as
  `/s3/pre-signed/...` (`{url, method, expiresAt}`, for POST also `formFields`, because a URL alone is not usable there).
  The header `generation-time-in-ms` (3 decimals) contains the generation time only, without JSON serialization and transfer.

  | Parameter               | Default                    | Description                                  |
  |-------------------------|----------------------------|----------------------------------------------|
  | `n`                     | 100                        | Number of URLs, 1 to 10000                   |
  | `method`                | `PUT`                      | `GET`, `PUT` or `POST`                       |
  | `scope`                 | `batch`                    | The scope (and thereby the bucket)           |
  | `prefix`                | `object-`                  | The object ids are `{prefix}1` to `{prefix}n` |
  | `validity-seconds`      | `demo.pre-signed-validity` | 1 to 604800 (7 days)                         |
  | `cache-control-seconds` | 0                          | GET only                                     |
  | `content-type`          | -                          | POST only                                    |

  Invalid values are answered with 400.
- New `PreSignedResultFactory`, used by both `S3Controller` and `PreSignedBatchController`.
- New script `src/test/curl/presign.sh [N] [METHOD] [RUNS]` (default `100 PUT 10`).
- 3 new tests in `S3ControllerIT`; README and CHANGELOG updated.

### Performance results

100 URLs per call, sequential calls, local Windows 10 machine, Java 25. Times in ms from `generation-time-in-ms`.
The rows were measured one after the other in the same JVM, so the later ones profit from a warmer JVM.

| Measurement                | First run | Min    | Median | Max     | Median per URL |
|----------------------------|-----------|--------|--------|---------|----------------|
| PUT, 10 runs, JVM just started | 166.462 | 52.713 | 71.993 | 102.921 | 0.72           |
| PUT, 30 runs               | 55.806    | 41.839 | 49.943 | 66.467  | 0.50           |
| GET, 10 runs               | 64.049    | 40.836 | 48.901 | 59.175  | 0.49           |
| POST, 10 runs              | 19.912    | 2.665  | 4.985  | 10.166  | 0.05           |

Min, median and max are without the first run. GET and PUT use the `S3Presigner` of the AWS SDK, POST is signed directly
by `s3-kit`.

### Verification

- `mvn clean verify` - 20 integration tests, 0 failures.
- `src/test/curl/run-tests.sh` against the running demo and rustfs: 79 passed, 0 failed.

---

## Costs

`Model Opus 5.6; Reasoning Default; 2.42$; 1.4 K input tokens; 34.5K output tokens`
