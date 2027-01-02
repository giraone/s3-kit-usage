#!/usr/bin/env bash
# Curl tests for all endpoints of the s3kit demo. Requires a running demo application.
# Usage: BASE_URL=http://localhost:8080 ./run-tests.sh
set -u
cd "$(dirname "${BASH_SOURCE[0]}")" || exit 1
# shellcheck source=lib.sh
source ./lib.sh

wait_for_server 30 || exit 2

SCOPE="curl-$(date +%s)-$$"
make_file "$WORK_DIR/large.bin" $((12 * 1024 * 1024))

echo "== authentication"
AUTH_USER=- request GET "/s3/download/$SCOPE/small.txt"
check_status "download without credentials is rejected" 401
AUTH_PASSWORD=wrong request GET "/s3/download/$SCOPE/small.txt"
check_status "download with wrong password is rejected" 401

echo "== upload and download with content type and length"
for spec in "small.txt:text/plain" "data.json:application/json" "image.png:image/png" "medium.bin:application/octet-stream"; do
  file="${spec%%:*}"; type="${spec#*:}"
  request POST "/s3/upload/$SCOPE/$file" -H "Content-Type: $type" --data-binary "@$RESOURCES/$file"
  check_status "upload $file" 200
  check_contains "upload $file response has key" "\"key\":\"$SCOPE/$file\"" "$(cat "$LAST_BODY")"
  check_contains "upload $file response has size" "\"size\":$(wc -c < "$RESOURCES/$file" | tr -d ' ')" "$(cat "$LAST_BODY")"
  request GET "/s3/download/$SCOPE/$file"
  check_status "download $file" 200
  check_contains "download $file content type" "$type" "$(header Content-Type)"
  check_eq "download $file content length" "$(wc -c < "$RESOURCES/$file" | tr -d ' ')" "$(header Content-Length)"
  check_same_file "download $file content" "$RESOURCES/$file" "$LAST_BODY"
done

echo "== large file (12 MiB), other user"
request POST "/s3/upload/$SCOPE/large.bin" -H "Content-Type: application/octet-stream" --data-binary "@$WORK_DIR/large.bin"
check_status "upload large.bin" 200
AUTH_USER=user-b request GET "/s3/download/$SCOPE/large.bin"
check_status "download large.bin as user-b" 200
check_same_file "download large.bin content" "$WORK_DIR/large.bin" "$LAST_BODY"

echo "== chunked upload (unknown length, multipart upload in S3)"
request POST "/s3/upload/$SCOPE/chunked.bin" -H "Content-Type: application/octet-stream" -H "Transfer-Encoding: chunked" --data-binary "@$WORK_DIR/large.bin"
check_status "chunked upload" 200
check_contains "chunked upload size" "\"size\":$((12 * 1024 * 1024))" "$(cat "$LAST_BODY")"
request GET "/s3/download/$SCOPE/chunked.bin"
check_same_file "chunked upload content" "$WORK_DIR/large.bin" "$LAST_BODY"

echo "== multipart/form-data upload (object id = part name)"
request POST "/s3/multipart-upload/$SCOPE" \
  -F "form-small.txt=@$(native_path "$RESOURCES/small.txt");type=text/plain" \
  -F "form-image.png=@$(native_path "$RESOURCES/image.png");type=image/png" \
  -F "form-large.bin=@$(native_path "$WORK_DIR/large.bin");type=application/octet-stream"
check_status "multipart upload" 200
check_contains "multipart response has first key" "$SCOPE/form-small.txt" "$(cat "$LAST_BODY")"
for spec in "form-small.txt:$RESOURCES/small.txt:text/plain" "form-image.png:$RESOURCES/image.png:image/png" "form-large.bin:$WORK_DIR/large.bin:application/octet-stream"; do
  IFS=: read -r id file type <<< "$spec"
  request GET "/s3/download/$SCOPE/$id"
  check_status "download $id" 200
  check_contains "download $id content type" "$type" "$(header Content-Type)"
  check_same_file "download $id content" "$file" "$LAST_BODY"
done

echo "== head object"
request HEAD "/s3/head/$SCOPE/small.txt" -I
check_status "head of existing object" 200
request HEAD "/s3/head/$SCOPE/does-not-exist" -I
check_status "head of missing object" 404

echo "== list objects"
request GET "/s3/list/$SCOPE"
check_status "list all objects of scope" 200
check_contains "list contains small.txt" "$SCOPE/small.txt" "$(cat "$LAST_BODY")"
check_contains "list contains form-image.png" "$SCOPE/form-image.png" "$(cat "$LAST_BODY")"
request GET "/s3/list/$SCOPE?prefix=form-"
check_status "list with prefix" 200
check_contains "list with prefix contains form-small.txt" "$SCOPE/form-small.txt" "$(cat "$LAST_BODY")"
if grep -q "$SCOPE/small.txt" "$LAST_BODY"; then fail "list with prefix excludes other objects"; else pass "list with prefix excludes other objects"; fi
request GET "/s3/list/$SCOPE-unknown"
check_contains "list of unknown scope is empty" '"keys":[]' "$(cat "$LAST_BODY")"
AUTH_USER=- request GET "/s3/list/$SCOPE"
check_status "list without credentials is rejected" 401

echo "== download disposition, download uri, path validation"
request GET "/s3/download/$SCOPE/small.txt"
if header Content-Disposition | grep -q .; then fail "inline download has no Content-Disposition"; else pass "inline download has no Content-Disposition"; fi
request GET "/s3/download/$SCOPE/small.txt?as-attachment=true"
check_contains "attachment download has Content-Disposition" "attachment" "$(header Content-Disposition)"
request POST "/s3/upload/$SCOPE/uri.txt" -H "Content-Type: text/plain" --data-binary "@$RESOURCES/small.txt"
check_contains "upload response has downloadUri" "/s3/download/$SCOPE/uri.txt" "$(cat "$LAST_BODY")"
request GET "/s3/download/$SCOPE/a..b"
check_status "object id with .. is rejected" 400
request GET "/s3/download/$SCOPE/a@b"
check_status "object id with invalid character is rejected" 400

echo "== object ids with subfolders"
request POST "/s3/upload/$SCOPE/sub/folder/small.txt" -H "Content-Type: text/plain" --data-binary "@$RESOURCES/small.txt"
check_status "upload to subfolder" 200
check_contains "upload to subfolder response has key" "\"key\":\"$SCOPE/sub/folder/small.txt\"" "$(cat "$LAST_BODY")"
request GET "/s3/download/$SCOPE/sub/folder/small.txt"
check_same_file "download from subfolder" "$RESOURCES/small.txt" "$LAST_BODY"
request GET "/s3/list/$SCOPE?prefix=sub/"
check_contains "list of subfolder" "$SCOPE/sub/folder/small.txt" "$(cat "$LAST_BODY")"
request DELETE "/s3/delete/$SCOPE/sub/folder/small.txt"
check_status "delete in subfolder" 204
request HEAD "/s3/head/$SCOPE/sub/folder/small.txt" -I
check_status "head of deleted object in subfolder" 404
request GET "/s3/download/$SCOPE/sub/../small.txt" --path-as-is
check_status "path traversal is rejected (by the firewall of Spring Security, before the authentication)" 401

echo "== pre-signed urls (direct access to S3 without credentials)"
request GET "/s3/pre-signed/$SCOPE/presigned.txt?method=PUT"
check_status "create pre-signed PUT url" 200
PUT_URL="$(sed -E 's/.*"url":"([^"]*)".*/\1/; s/\\u0026/\&/g' "$LAST_BODY")"
curl -s -o /dev/null -w '%{http_code}' -X PUT -H "Content-Type: text/plain" --data-binary "@$RESOURCES/small.txt" "$PUT_URL" > "$WORK_DIR/put.status"
check_eq "upload with pre-signed PUT url" "200" "$(cat "$WORK_DIR/put.status")"
request GET "/s3/pre-signed/$SCOPE/presigned.txt?method=GET&cache-control-seconds=60"
check_status "create pre-signed GET url" 200
GET_URL="$(sed -E 's/.*"url":"([^"]*)".*/\1/; s/\\u0026/\&/g' "$LAST_BODY")"
curl -s -o "$WORK_DIR/presigned.out" "$GET_URL"
check_same_file "download with pre-signed GET url" "$RESOURCES/small.txt" "$WORK_DIR/presigned.out"
request GET "/s3/pre-signed/$SCOPE/presigned-post.png?method=POST&content-type=image/png"
check_status "create pre-signed POST" 200
check_contains "pre-signed POST response has method" '"method":"POST"' "$(cat "$LAST_BODY")"
POST_URL="$(json_string url)"
POST_FIELDS=()
for name in key Content-Type x-amz-algorithm x-amz-credential x-amz-date policy x-amz-signature; do
  POST_FIELDS+=(--form-string "$name=$(json_string "$name")")
done
POST_FILE="file=@$(native_path "$RESOURCES/image.png")"
# A manipulated key must be rejected, because it is part of the signed policy (not verified by s3mock)
if [[ "${S3_VERIFIES_SIGNATURE:-true}" == "true" ]]; then
  POST_STATUS="$(curl -s -o /dev/null -w '%{http_code}' --form-string "key=$SCOPE/other.png" "${POST_FIELDS[@]:2}" -F "$POST_FILE" "$POST_URL")"
  check_eq "upload with pre-signed POST and other key is rejected" "403" "$POST_STATUS"
fi
POST_STATUS="$(curl -s -o /dev/null -w '%{http_code}' "${POST_FIELDS[@]}" -F "$POST_FILE" "$POST_URL")"
check_contains "upload with pre-signed POST" "|$POST_STATUS|" "|200|204|"
request GET "/s3/download/$SCOPE/presigned-post.png"
check_status "download of pre-signed POST upload" 200
check_contains "download of pre-signed POST upload content type" "image/png" "$(header Content-Type)"
check_same_file "download of pre-signed POST upload content" "$RESOURCES/image.png" "$LAST_BODY"

echo "== pre-signed POST with wildcard and conditions"
request POST "/s3/pre-signed-post-with-wildcard" -H "Content-Type: application/json" --data-binary \
  '{"scope":"'"$SCOPE"'","objectId":"wild/${filename}","conditions":[["starts-with","$key","'"$SCOPE"'/"],["content-length-range",1,100000]]}'
check_status "create pre-signed POST with wildcard" 200
check_contains "pre-signed POST with wildcard has key" "\"key\":\"$SCOPE/wild/\${filename}\"" "$(cat "$LAST_BODY")"
POST_URL="$(json_string url)"
POST_FIELDS=()
for name in key x-amz-algorithm x-amz-credential x-amz-date policy x-amz-signature; do
  POST_FIELDS+=(--form-string "$name=$(json_string "$name")")
done
# s3mock neither replaces ${filename} nor verifies the policy
if [[ "${S3_VERIFIES_SIGNATURE:-true}" == "true" ]]; then
  for file in small.txt data.json; do
    POST_STATUS="$(curl -s -o /dev/null -w '%{http_code}' "${POST_FIELDS[@]}" -F "file=@$(native_path "$RESOURCES/$file")" "$POST_URL")"
    check_contains "upload $file with wildcard" "|$POST_STATUS|" "|200|204|"
    request GET "/s3/download/$SCOPE/wild/$file"
    check_same_file "download of wildcard upload wild/$file" "$RESOURCES/$file" "$LAST_BODY"
  done
  POST_STATUS="$(curl -s -o /dev/null -w '%{http_code}' "${POST_FIELDS[@]}" -F "file=@$(native_path "$RESOURCES/medium.bin")" "$POST_URL")"
  check_eq "upload larger than content-length-range is rejected" "400" "$POST_STATUS"
  POST_STATUS="$(curl -s -o /dev/null -w '%{http_code}' --form-string 'key=other/${filename}' "${POST_FIELDS[@]:2}" -F "file=@$(native_path "$RESOURCES/small.txt")" "$POST_URL")"
  check_eq "upload with key outside of the prefix is rejected" "403" "$POST_STATUS"
fi
request POST "/s3/pre-signed-post-with-wildcard" -H "Content-Type: application/json" --data-binary '{"scope":"'"$SCOPE"'","conditions":[["unknown"]]}'
check_status "invalid condition is rejected" 400
AUTH_USER=- request GET "/s3/pre-signed/$SCOPE/presigned.txt"
check_status "pre-signed url without credentials is rejected" 401

echo "== delete object"
request DELETE "/s3/delete/$SCOPE/small.txt"
check_status "delete object" 204
request HEAD "/s3/head/$SCOPE/small.txt" -I
check_status "head of deleted object" 404
request GET "/s3/download/$SCOPE/small.txt"
check_status "download of deleted object" 404
request GET "/s3/list/$SCOPE"
if grep -q "$SCOPE/small.txt" "$LAST_BODY"; then fail "deleted object not listed"; else pass "deleted object not listed"; fi

echo "== errors"
request GET "/s3/download/$SCOPE/does-not-exist"
check_status "download of missing object" 404

summary
