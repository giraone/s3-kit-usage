# s3kit-demo

Spring Boot demo for the [s3-kit library](https://github.com/giraone/s3-kit/README.md).

## Build and run

Install the s3-kit library first (`mvn clean install` in the parent directory) or use a released one from Maven Central.

Tests: `mvn clean verify` (Testcontainers with `rustfs/rustfs:1.1.0`).

Run:

- Run S3 service (*rustfs*) using *docker compose* locally on port 9000: `cd docker; docker compose -f docker-compose-services-rustfs.yml up -d; cd -`
- `mvn spring-boot:run` (needs an S3 service endpoint, default S3 endpoint is `http://localhost:9000`)

The *rustfs* S3 service has an admin UI on `http://localhost:9001` with user/password `minioadmin`.

## API (basic authentication, users `user-a` and `user-b`, password `change-me`)

The S3 key is `{scope}/{objectId}`. The `objectId` may contain subfolders, e.g. `path/file.txt`.

| Method and path                        | Description                                                                                                                      |
|-----------------------------------------------------------------------------------|----------------------------------------------------------------------------------------------------------------------------------|
| `POST /s3/upload/{scope}/{objectId}`   | Body is streamed to S3. Content type and length from the headers.<br>Without `Content-Length` (chunked) a multipart upload is used. |
| `GET /s3/download/{scope}/{objectId}[?as-attachment=true]` | Streams the object to the client (inline, or with `Content-Disposition: attachment`).                                  |
| `HEAD /s3/head/{scope}/{objectId}`     | 200 if the object exists, 404 otherwise.                                                                                         |
| `DELETE /s3/delete/{scope}/{objectId}` | Deletes the object (204).                                                                                                        |
| `GET /s3/list/{scope}[?prefix=]`       | Lists the keys of the scope,<br>optionally restricted to objectIds starting with `prefix` (JSON `{bucket, keys}`).                  |
| `GET /s3/pre-signed/{scope}/{objectId}[?method=GET\|PUT&cache-control-seconds=n]` | Pre-signed URL (JSON `{url, method, expiresAt}`) for direct download/upload at S3 without credentials. Validity: `demo.pre-signed-validity` (default 1h). |
| `GET /s3/pre-signed/{scope}/{objectId}?method=POST[&content-type=t]` | Pre-signed POST (JSON `{url, method, expiresAt, formFields}`) for uploads with an HTML form (`multipart/form-data`).<br>All `formFields` must be sent unchanged, followed by the content in the field `file`. |
| `POST /s3/pre-signed-post-with-wildcard` | Pre-signed POST for files with different names, restricted by conditions. All parameters are in the JSON body, see [below](#pre-signed-post-with-wildcard-and-conditions). |
| `GET /s3/pre-signed-batch[?n=100&method=GET\|PUT\|POST&scope=batch&prefix=object-&validity-seconds=n&cache-control-seconds=n&content-type=t]` | Generates `n` (default 100, max. 10000) pre-signed URLs (default `PUT`) for the objects `{scope}/{prefix}1..n`.<br>JSON array with the same elements as above. The response header `generation-time-in-ms` contains the time spent for the generation. |
| `POST /s3/multipart-upload/{scope}`    | `multipart/form-data`; the part `name` is the `objectId`.<br>Content type and size from the part.                                   |

Scopes and object ids may only contain letters, digits, `_`, `.`, `-` and spaces (no `..`), otherwise `400`.
Object ids may contain also `/` as separator, but not at the beginning or the end and not twice in a row (`//`).
URLs containing `//`, `/./` or `/../` are already rejected by the firewall of Spring Security (`401`).
Upload responses contain a `downloadUri`.

### Tests using the application's API

```bash
scope=my-scope-$RANDOM

curl -u user-a:change-me -H 'Content-Type: text/plain' --data-binary @src/test/curl/resources/small.txt "localhost:8080/s3/upload/$scope/small.txt"
curl -u user-a:change-me -o out.txt localhost:8080/s3/download/$scope/small.txt

curl -u user-a:change-me -H 'Content-Type: text/plain' --data-binary @src/test/curl/resources/document.pdf "localhost:8080/s3/upload/$scope/document.pdf"
curl -u user-a:change-me -o out.pdf localhost:8080/s3/download/$scope/document.pdf

# multipart upload
curl -u user-a:change-me -F 'image.png=@src/test/curl/resources/image.png' -F 'data.json=@src/test/curl/resources/data.json' "localhost:8080/s3/multipart-upload/$scope"
```

### Tests using pre-signed URLs

```bash
scope=my-scope-$RANDOM
# presigned upload using PUT
url_put=$(curl -u user-a:change-me "localhost:8080/s3/pre-signed/$scope/presigned-put.xml?method=PUT" | jq -r '.url')
echo curl --silent -X PUT --data-binary @pom.xml "$url_put"
curl --silent -X PUT --data-binary @pom.xml "$url_put"

# presigned download for comparison
url_get=$(curl -u user-a:change-me "localhost:8080/s3/pre-signed/$scope/presigned-put.xml?method=GET" | jq -r '.url')
# Above request results in sth. like 'http://localhost:9000/v1-01/$scope/pom.xml?X-Amz-Algorithm=AWS4-HMAC-SHA256&X-Amz-Credential=...&X-Amz-Expires=3600&X-Amz-Signature=...'
echo curl -s -o _presigned-put.xml "$url_get"
curl -s -o _presigned-put.xml "$url_get"
diff pom.xml _presigned-put.xml && echo "Content is equal"; rm _presigned-put.xml

# presigned upload using POST and multipart/form-data
json=$(curl -u user-a:change-me "localhost:8080/s3/pre-signed/$scope/presigned-post.xml?method=POST&content-type=text/xml")
fields=(); while IFS= read -r field; do fields+=(--form-string "$field"); done < <(jq -r '.formFields | to_entries[] | "\(.key)=\(.value)"' <<< "$json" | tr -d '\r')
url_post=$(jq -r '.url' <<< "$json")
echo curl "${fields[@]}" -F 'file=@pom.xml' "$url_post"
curl "${fields[@]}" -F 'file=@pom.xml' "$url_post"

# presigned download for comparison
url_get=$(curl -u user-a:change-me "localhost:8080/s3/pre-signed/$scope/presigned-post.xml?method=GET" | jq -r '.url')
# Above request results in sth. like 'http://localhost:9000/v1-01/$scope/pom.xml?X-Amz-Algorithm=AWS4-HMAC-SHA256&X-Amz-Credential=...&X-Amz-Expires=3600&X-Amz-Signature=...'
echo curl -s -o _presigned-post.xml "$url_get"
curl -s -o _presigned-post.xml "$url_get"
diff pom.xml _presigned-post.xml && echo "Content is equal"; rm _presigned-post.xml
```

## Pre-signed POST with wildcard and conditions

`POST /s3/pre-signed-post-with-wildcard` expects a JSON body and returns `{url, method, expiresAt, formFields}`:

```json
{
  "scope": "uploads",
  "objectId": "${filename}",
  "contentType": "text/xml",
  "validitySeconds": 600,
  "conditions": [
    ["starts-with", "$key", "uploads/"],
    ["content-length-range", 1, 1000000]
  ]
}
```

- Only `scope` is required. `objectId` defaults to `${filename}`, which S3 replaces with the name of the uploaded file.
- `conditions` use the [AWS notation](https://docs.aws.amazon.com/AmazonS3/latest/API/sigv4-HTTPPOSTConstructPolicy.html):
  `["starts-with", "$field", "prefix"]`, `["eq", "$field", "value"]`, `{"field": "value"}` and
  `["content-length-range", min, max]`. `$key` is the complete S3 key `{scope}/{objectId}`.
- The key is always restricted to the part before `${filename}`, conditions can only restrict it further. Within this
  prefix the client can choose any key, and also overwrite existing objects.
- Without a `content-length-range` the size is not limited.
- For conditions on other fields (e.g. `$Content-Type`, `$x-amz-meta-...`) the client has to add the form field itself.
- Invalid or unknown input is answered with `400`. *s3mock* supports neither `${filename}` nor conditions.

### Tests for pre-signed POST with wildcard and conditions

```bash
json=$(curl -u user-a:change-me -H 'Content-Type: application/json' -d '{"scope":"uploads","conditions":[["content-length-range",1,1000000]]}' "localhost:8080/s3/pre-signed-post-with-wildcard")
fields=(); while IFS= read -r field; do fields+=(--form-string "$field"); done < <(jq -r '.formFields | to_entries[] | "\(.key)=\(.value)"' <<< "$json" | tr -d '\r')
url_post=$(jq -r '.url' <<< "$json")
curl "${fields[@]}" -F 'file=@pom.xml' "$url_post"
curl -u user-a:change-me localhost:8080/s3/download/uploads/pom.xml

json=$(curl -u user-a:change-me -H 'Content-Type: application/json' -d '{"scope":"uploads", "objectId": "path/${filename}", "conditions":[["content-length-range",1,1000000]]}' "localhost:8080/s3/pre-signed-post-with-wildcard")
fields=(); while IFS= read -r field; do fields+=(--form-string "$field"); done < <(jq -r '.formFields | to_entries[] | "\(.key)=\(.value)"' <<< "$json" | tr -d '\r')
url_post=$(jq -r '.url' <<< "$json")
curl "${fields[@]}" -F 'file=@pom.xml' "$url_post"
curl -u user-a:change-me localhost:8080/s3/download/uploads/path/pom.xml
```

## Buckets

The demo creates 10 buckets (see [BucketMaintainer.java](src/main/java/com/giraone/s3kit/demo/service/BucketMaintainer.java).
The objects mapped into these buckets (see [DefaultJobToBucketMapper.java](src/main/java/com/giraone/s3kit/demo/buckets/DefaultObjectToBucketMapper.java).

## Large files

Nothing is held completely in memory: raw uploads stream from the request, multipart files are spooled to
temporary files by Tomcat (threshold 1 MB), downloads stream from S3 to the response.

## Curl tests

`src/test/curl` contains manual end-to-end tests with curl for all endpoints (needs a running demo and S3):

```
src/test/curl/run-tests.sh            # BASE_URL, AUTH_USER, AUTH_PASSWORD can be overridden
```

With *s3mock* use `S3_VERIFIES_SIGNATURE=false`, because it does not verify signatures and policies (skips the checks,
that a manipulated pre-signed POST is rejected, and the uploads with `${filename}`).

`presign.sh` is a performance test for the generation of pre-signed URLs:

```
src/test/curl/presign.sh [N] [METHOD] [RUNS]   # default: 100 PUT 10
```

`lib.sh` is a reusable helper library (`request`, `header`, `check_status`, `check_eq`, `check_contains`,
`check_same_file`, `json_string`, `native_path`, `make_file`, `wait_for_server`, `summary`) for further manual tests. `run-tests.sh` reports
PASS/FAIL per check and exits with a non-zero code on failures. The example files in `src/test/curl/resources/`
(text, JSON, PNG, 1 MiB binary) are used; a 12 MiB file is generated per run.
