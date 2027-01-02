# 1.3.2-SNAPSHOT (2027-01-02)

- Use s3-kit 1.3.2 (released version)
- New endpoint `POST /s3/pre-signed-post-with-wildcard` for pre-signed POST uploads with `${filename}` and conditions.
- Object ids may contain subfolders (`path/file.txt`) in all endpoints.
- Integration tests use `rustfs/rustfs:1.1.0` instead of `adobe/s3mock`.
- Unknown properties in JSON request bodies are rejected with 400.
- New endpoint `GET /s3/pre-signed-batch` to generate n pre-signed URLs and performance test `src/test/curl/presign.sh`.
- Pre-signed POST uploads (HTML forms): `GET /s3/pre-signed/{scope}/{objectId}?method=POST[&content-type=...]`.

# 1.3.1-SNAPSHOT (2027-01-01)

- Use s3-kit 1.3.1-SNAPSHOT.
- Fix curl tests on Windows: rustfs data in a named docker volume (multipart uploads failed with a bind mount), native paths for `curl -F`.

# 1.3.0-SNAPSHOT (2026-12-10)

- Use s3-kit 1.3.0-SNAPSHOT. Features from oms-sample: pre-signed URLs, path validation, inline/attachment download, `downloadUri` in upload results.

# 1.2.0-SNAPSHOT (2026-11-28)

- Upgrade to Spring Boot 4.2.0, s3-kit 1.2.0-SNAPSHOT

# 1.1.0-SNAPSHOT (2026-11-01)

- Upgrade to Spring Boot 4.1.2, s3-kit 1.1.0-SNAPSHOT

# 1.0.0-SNAPSHOT (2026-10-20)

- Initial version.
