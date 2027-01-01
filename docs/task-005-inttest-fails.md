# Some curl integration tests fail

Run the application locally using `mvn spring-boot:run` against S3 object storage using rustfs/rustfs.
The run the integration test [src/test/curl/run-tests.sh](../src/test/curl/run-tests.sh).
Some tests fails.
Find out, why they fail and fix the problems.

## Findings

Before the fix, 56 checks passed and 16 failed. There were two independent causes. Neither was in the Java code,
in *s3-kit* or in the *rustfs* update from 1.0.7 to 1.1.0.

1. **Chunked upload returned 404 (3 checks).**
   *rustfs* cannot complete a multipart upload, when its data directory is a bind mount on a Windows host.
   `CompleteMultipartUpload` fails with `NoSuchKey`, and the *rustfs* log shows
   `reliable_rename failed ... No such file or directory`.

   | rustfs version | Bind mount (Windows) | Named volume |
   |----------------|----------------------|--------------|
   | 1.0.7          | fails (404)          | works        |
   | 1.1.0          | fails (404)          | works        |

2. **`multipart/form-data` upload was never sent (13 checks, including follow-ups).**
   Git Bash on Windows garbles the path in `curl -F "name=@/c/...;type=..."`, so curl could not open the files
   (`curl: (26) Failed to open/read local data`).

## Changes

- [docker-compose-services-rustfs.yml](../docker/docker-compose-services-rustfs.yml): *rustfs* data is stored in the
  named volume `rustfs-data` instead of a bind mount. *rustfs* starts only after `volume-permission-helper` has
  completed successfully.
- [lib.sh](../src/test/curl/lib.sh): new function `native_path`, which converts a path with `cygpath -m`, if available.
  On other systems the path is unchanged.
- [run-tests.sh](../src/test/curl/run-tests.sh): uses `native_path` for the `curl -F` uploads.
- [README.md](../README.md) and [CHANGELOG.md](../CHANGELOG.md) updated.

## Verification

- `run-tests.sh` against *rustfs* 1.1.0 with the named volume: 72 passed, 0 failed.
- `run-tests.sh` against the old container with the bind mount: 69 passed, 3 failed (only the chunked upload).
- `mvn verify`: 16 integration tests passed.

## Notes

- An existing `s3` container must be recreated to use the named volume:
  `cd docker; docker compose -f docker-compose-services-rustfs.yml up -d`.
  The new volume is empty. Existing objects remain in the old bind mount directory (`${CONTAINER_DATA}/s3kit/rustfs/volume`),
  but are not visible in *rustfs*.
