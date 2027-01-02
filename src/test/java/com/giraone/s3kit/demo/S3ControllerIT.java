package com.giraone.s3kit.demo;

import com.giraone.s3kit.S3Service;
import com.giraone.s3kit.demo.service.BucketResolver;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.SequenceInputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.charset.StandardCharsets;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class S3ControllerIT {

    private static final GenericContainer<?> S3_CONTAINER = RustFsTestContainer.create();
    private static final int MIB = 1024 * 1024;
    private static final String BOUNDARY = "----s3kitDemoBoundary";

    static {
        S3_CONTAINER.start();
    }

    @DynamicPropertySource
    static void s3Properties(final DynamicPropertyRegistry registry) {
        registry.add("s3-properties.endpoint", () -> RustFsTestContainer.endpoint(S3_CONTAINER));
        registry.add("s3-properties.access-key", () -> RustFsTestContainer.ACCESS_KEY);
        registry.add("s3-properties.secret-key", () -> RustFsTestContainer.SECRET_KEY);
    }

    @LocalServerPort
    private int port;

    @Autowired
    private S3Service s3Service;

    @Autowired
    private BucketResolver bucketResolver;

    private final HttpClient client = HttpClient.newHttpClient();

    private static String basic(final String user, final String password) {
        return "Basic " + Base64.getEncoder().encodeToString((user + ":" + password).getBytes(StandardCharsets.UTF_8));
    }

    private URI uri(final String path) {
        return URI.create("http://localhost:" + port + path);
    }

    /** Generates content on the fly, so the test itself never holds the complete content. */
    private static InputStream generated(final long size) {
        return new InputStream() {
            private long pos;

            @Override
            public int read() {
                return pos < size ? 'a' + (int) (pos++ % 26) : -1;
            }

            @Override
            public int read(final byte[] b, final int off, final int len) {
                if (pos >= size) {
                    return -1;
                }
                final int n = (int) Math.min(len, size - pos);
                for (int i = 0; i < n; i++) {
                    b[off + i] = (byte) ('a' + (int) ((pos + i) % 26));
                }
                pos += n;
                return n;
            }
        };
    }

    private static String sha256(final InputStream in) throws IOException, NoSuchAlgorithmException {
        final MessageDigest digest = MessageDigest.getInstance("SHA-256");
        try (DigestInputStream din = new DigestInputStream(in, digest)) {
            din.transferTo(java.io.OutputStream.nullOutputStream());
        }
        return HexFormat.of().formatHex(digest.digest());
    }

    @Test
    void bucketsAreCreatedOnStartup() {
        // act
        final var buckets = s3Service.listBuckets();
        // assert
        assertThat(bucketResolver.usedBucketNames()).hasSize(10).allSatisfy(b -> assertThat(buckets).contains(b));
    }

    @Test
    void requestWithoutCredentialsIsRejected() throws Exception {
        // arrange
        final HttpRequest request = HttpRequest.newBuilder(uri("/s3/download/scope/x")).GET().build();
        // act
        final HttpResponse<Void> response = client.send(request, BodyHandlers.discarding());
        // assert
        assertThat(response.statusCode()).isEqualTo(401);
    }

    @Test
    void wrongPasswordIsRejected() throws Exception {
        // arrange
        final HttpRequest request = HttpRequest.newBuilder(uri("/s3/download/scope/x"))
            .header("Authorization", basic("user-a", "wrong")).GET().build();
        // act
        final HttpResponse<Void> response = client.send(request, BodyHandlers.discarding());
        // assert
        assertThat(response.statusCode()).isEqualTo(401);
    }

    @Test
    void uploadWithContentLengthAndDownload() throws Exception {
        // arrange
        final long size = 12L * MIB;
        final HttpRequest upload = HttpRequest.newBuilder(uri("/s3/upload/scope-1/big.bin"))
            .header("Authorization", basic("user-a", "change-me"))
            .header("Content-Type", "application/x-demo")
            .POST(BodyPublishers.fromPublisher(BodyPublishers.ofInputStream(() -> generated(size)), size))
            .build();
        // act
        final HttpResponse<String> uploadResponse = client.send(upload, BodyHandlers.ofString());
        final HttpResponse<InputStream> download = client.send(
            HttpRequest.newBuilder(uri("/s3/download/scope-1/big.bin"))
                .header("Authorization", basic("user-b", "change-me")).GET().build(),
            BodyHandlers.ofInputStream());
        final String downloadedHash = sha256(download.body());
        // assert
        assertThat(uploadResponse.statusCode()).isEqualTo(200);
        assertThat(uploadResponse.body()).contains("\"key\":\"scope-1/big.bin\"").contains("\"size\":" + size);
        assertThat(download.statusCode()).isEqualTo(200);
        assertThat(download.headers().firstValue("Content-Type")).contains("application/x-demo");
        assertThat(download.headers().firstValueAsLong("Content-Length")).hasValue(size);
        assertThat(downloadedHash).isEqualTo(sha256(generated(size)));
        assertThat(s3Service.headObject(bucketResolver.resolveBucket("scope-1"), "scope-1/big.bin")).isEqualTo(200);
    }

    @Test
    void uploadChunkedUsesMultipartUpload() throws Exception {
        // arrange
        final long size = 11L * MIB;
        final HttpRequest upload = HttpRequest.newBuilder(uri("/s3/upload/scope-2/chunked.bin"))
            .header("Authorization", basic("user-a", "change-me"))
            .header("Content-Type", "application/octet-stream")
            .POST(BodyPublishers.ofInputStream(() -> generated(size)))
            .build();
        // act
        final HttpResponse<String> uploadResponse = client.send(upload, BodyHandlers.ofString());
        final HttpResponse<InputStream> download = client.send(
            HttpRequest.newBuilder(uri("/s3/download/scope-2/chunked.bin"))
                .header("Authorization", basic("user-a", "change-me")).GET().build(),
            BodyHandlers.ofInputStream());
        // assert
        assertThat(uploadResponse.statusCode()).isEqualTo(200);
        assertThat(uploadResponse.body()).contains("\"size\":" + size);
        assertThat(sha256(download.body())).isEqualTo(sha256(generated(size)));
    }

    @Test
    void downloadOfMissingObjectIsNotFound() throws Exception {
        // arrange
        final HttpRequest request = HttpRequest.newBuilder(uri("/s3/download/scope-3/missing"))
            .header("Authorization", basic("user-a", "change-me")).GET().build();
        // act
        final HttpResponse<Void> response = client.send(request, BodyHandlers.discarding());
        // assert
        assertThat(response.statusCode()).isEqualTo(404);
    }

    @Test
    void multipartUploadWithTwoFiles() throws Exception {
        // arrange
        final long bigSize = 6L * MIB;
        final String head1 = "--" + BOUNDARY + "\r\nContent-Disposition: form-data; name=\"first.txt\"; filename=\"a.txt\"\r\n"
            + "Content-Type: text/plain\r\n\r\n";
        final String head2 = "\r\n--" + BOUNDARY + "\r\nContent-Disposition: form-data; name=\"second.bin\"; filename=\"b.bin\"\r\n"
            + "Content-Type: application/x-big\r\n\r\n";
        final String tail = "\r\n--" + BOUNDARY + "--\r\n";
        final HttpRequest upload = HttpRequest.newBuilder(uri("/s3/multipart-upload/scope-4"))
            .header("Authorization", basic("user-a", "change-me"))
            .header("Content-Type", "multipart/form-data; boundary=" + BOUNDARY)
            .POST(BodyPublishers.ofInputStream(() -> new SequenceInputStream(java.util.Collections.enumeration(java.util.List.of(
                new ByteArrayInputStream(head1.getBytes(StandardCharsets.UTF_8)),
                new ByteArrayInputStream("hello".getBytes(StandardCharsets.UTF_8)),
                new ByteArrayInputStream(head2.getBytes(StandardCharsets.UTF_8)),
                generated(bigSize),
                new ByteArrayInputStream(tail.getBytes(StandardCharsets.UTF_8)))))))
            .build();
        // act
        final HttpResponse<String> response = client.send(upload, BodyHandlers.ofString());
        final HttpResponse<String> first = client.send(
            HttpRequest.newBuilder(uri("/s3/download/scope-4/first.txt"))
                .header("Authorization", basic("user-a", "change-me")).GET().build(),
            BodyHandlers.ofString());
        final HttpResponse<InputStream> second = client.send(
            HttpRequest.newBuilder(uri("/s3/download/scope-4/second.bin"))
                .header("Authorization", basic("user-a", "change-me")).GET().build(),
            BodyHandlers.ofInputStream());
        // assert
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body()).contains("scope-4/first.txt").contains("scope-4/second.bin");
        assertThat(first.body()).isEqualTo("hello");
        assertThat(first.headers().firstValue("Content-Type")).hasValueSatisfying(v -> assertThat(v).startsWith("text/plain"));
        assertThat(second.headers().firstValue("Content-Type")).contains("application/x-big");
        assertThat(sha256(second.body())).isEqualTo(sha256(generated(bigSize)));
    }

    private HttpResponse<String> call(final String method, final String path) throws Exception {
        return client.send(HttpRequest.newBuilder(uri(path))
            .header("Authorization", basic("user-a", "change-me"))
            .method(method, BodyPublishers.noBody()).build(), BodyHandlers.ofString());
    }

    private void putObject(final String scope, final String objectId) throws Exception {
        final HttpResponse<String> response = client.send(HttpRequest.newBuilder(uri("/s3/upload/" + scope + "/" + objectId))
            .header("Authorization", basic("user-a", "change-me"))
            .header("Content-Type", "text/plain")
            .POST(BodyPublishers.ofString("content")).build(), BodyHandlers.ofString());
        assertThat(response.statusCode()).isEqualTo(200);
    }

    @Test
    void headObject() throws Exception {
        // arrange
        putObject("scope-5", "exists.txt");
        // act
        final HttpResponse<String> found = call("HEAD", "/s3/head/scope-5/exists.txt");
        final HttpResponse<String> notFound = call("HEAD", "/s3/head/scope-5/missing.txt");
        // assert
        assertThat(found.statusCode()).isEqualTo(200);
        assertThat(notFound.statusCode()).isEqualTo(404);
    }

    @Test
    void deleteObject() throws Exception {
        // arrange
        putObject("scope-6", "to-delete.txt");
        // act
        final HttpResponse<String> deleted = call("DELETE", "/s3/delete/scope-6/to-delete.txt");
        // assert
        assertThat(deleted.statusCode()).isEqualTo(204);
        assertThat(call("HEAD", "/s3/head/scope-6/to-delete.txt").statusCode()).isEqualTo(404);
        assertThat(call("GET", "/s3/download/scope-6/to-delete.txt").statusCode()).isEqualTo(404);
    }

    @Test
    void listObjects() throws Exception {
        // arrange
        putObject("scope-7", "a-1.txt");
        putObject("scope-7", "a-2.txt");
        putObject("scope-7", "b-1.txt");
        // act
        final HttpResponse<String> all = call("GET", "/s3/list/scope-7");
        final HttpResponse<String> withPrefix = call("GET", "/s3/list/scope-7?prefix=a-");
        final HttpResponse<String> empty = call("GET", "/s3/list/scope-unknown");
        // assert
        assertThat(all.statusCode()).isEqualTo(200);
        assertThat(all.body()).contains("scope-7/a-1.txt", "scope-7/a-2.txt", "scope-7/b-1.txt");
        assertThat(withPrefix.body()).contains("scope-7/a-1.txt", "scope-7/a-2.txt").doesNotContain("b-1.txt");
        assertThat(empty.body()).contains("\"keys\":[]");
    }

    @Test
    void newEndpointsRequireAuthentication() throws Exception {
        // act
        final HttpResponse<String> response = client.send(
            HttpRequest.newBuilder(uri("/s3/list/scope-7")).GET().build(), BodyHandlers.ofString());
        // assert
        assertThat(response.statusCode()).isEqualTo(401);
    }

    @Test
    void invalidObjectIdIsRejected() throws Exception {
        // act
        final HttpResponse<String> traversal = call("GET", "/s3/download/scope-8/a..b");
        final HttpResponse<String> badChars = call("GET", "/s3/download/scope-8/a%40b");
        // assert
        assertThat(traversal.statusCode()).isEqualTo(400);
        assertThat(badChars.statusCode()).isEqualTo(400);
    }

    @Test
    void downloadIsInlineUnlessAttachmentIsRequested() throws Exception {
        // arrange
        putObject("scope-9", "disp.txt");
        // act
        final HttpResponse<String> inline = call("GET", "/s3/download/scope-9/disp.txt");
        final HttpResponse<String> attachment = call("GET", "/s3/download/scope-9/disp.txt?as-attachment=true");
        // assert
        assertThat(inline.headers().firstValue("Content-Disposition")).isEmpty();
        assertThat(attachment.headers().firstValue("Content-Disposition"))
            .contains("attachment; filename=\"disp.txt\"");
    }

    @Test
    void uploadResponseContainsDownloadUri() throws Exception {
        // act
        final HttpResponse<String> response = client.send(HttpRequest.newBuilder(uri("/s3/upload/scope-10/uri.txt"))
            .header("Authorization", basic("user-a", "change-me"))
            .header("Content-Type", "text/plain")
            .POST(BodyPublishers.ofString("content")).build(), BodyHandlers.ofString());
        // assert
        assertThat(response.body()).contains("\"downloadUri\":\"http://localhost:" + port + "/s3/download/scope-10/uri.txt\"");
    }

    @Test
    void preSignedUrlsAllowUploadAndDownloadWithoutCredentials() throws Exception {
        // arrange
        final String content = "via pre-signed url";
        final String putJson = call("GET", "/s3/pre-signed/scope-11/ps.txt?method=PUT").body();
        final String getJson = call("GET", "/s3/pre-signed/scope-11/ps.txt?method=GET&cache-control-seconds=60").body();
        final URI putUrl = URI.create(extractUrl(putJson));
        final URI getUrl = URI.create(extractUrl(getJson));
        // act
        final HttpResponse<String> put = client.send(HttpRequest.newBuilder(putUrl)
            .PUT(BodyPublishers.ofString(content)).build(), BodyHandlers.ofString());
        final HttpResponse<String> get = client.send(HttpRequest.newBuilder(getUrl).GET().build(), BodyHandlers.ofString());
        // assert
        assertThat(put.statusCode()).isEqualTo(200);
        assertThat(get.statusCode()).isEqualTo(200);
        assertThat(get.body()).isEqualTo(content);
        assertThat(get.headers().firstValue("Cache-Control")).contains("max-age=60");
        assertThat(call("GET", "/s3/download/scope-11/ps.txt").body()).isEqualTo(content);
    }

    @Test
    void preSignedPostAllowsFormUploadWithoutCredentials() throws Exception {
        // arrange
        final String content = "via pre-signed post";
        final JsonNode json = new ObjectMapper().readTree(
            call("GET", "/s3/pre-signed/scope-12/post.txt?method=POST&content-type=text/plain").body());
        // act
        final HttpResponse<String> post = postForm(json, "post.txt", content);
        final HttpResponse<String> download = call("GET", "/s3/download/scope-12/post.txt");
        // assert
        assertThat(json.get("method").asString()).isEqualTo("POST");
        assertThat(post.statusCode()).isBetween(200, 204);
        assertThat(download.body()).isEqualTo(content);
        assertThat(download.headers().firstValue("Content-Type")).hasValueSatisfying(v -> assertThat(v).startsWith("text/plain"));
    }

    private HttpResponse<String> postForm(final JsonNode json, final String fileName, final String content) throws Exception {
        final StringBuilder body = new StringBuilder();
        json.get("formFields").properties().forEach(field -> body.append("--").append(BOUNDARY)
            .append("\r\nContent-Disposition: form-data; name=\"").append(field.getKey()).append("\"\r\n\r\n")
            .append(field.getValue().asString()).append("\r\n"));
        body.append("--").append(BOUNDARY)
            .append("\r\nContent-Disposition: form-data; name=\"file\"; filename=\"").append(fileName).append("\"\r\n\r\n")
            .append(content).append("\r\n--").append(BOUNDARY).append("--\r\n");
        return client.send(HttpRequest.newBuilder(URI.create(json.get("url").asString()))
            .header("Content-Type", "multipart/form-data; boundary=" + BOUNDARY)
            .POST(BodyPublishers.ofString(body.toString())).build(), BodyHandlers.ofString());
    }

    private HttpResponse<String> postJson(final String path, final String json) throws Exception {
        return client.send(HttpRequest.newBuilder(uri(path))
            .header("Authorization", basic("user-a", "change-me"))
            .header("Content-Type", "application/json")
            .POST(BodyPublishers.ofString(json)).build(), BodyHandlers.ofString());
    }

    @Test
    void preSignedPostWithWildcardUploadsFilesWithinConditions() throws Exception {
        // arrange
        final JsonNode json = new ObjectMapper().readTree(postJson("/s3/pre-signed-post-with-wildcard", """
            {"scope": "scope-14", "conditions": [["starts-with", "$key", "scope-14/"], ["content-length-range", 3, 10]]}""").body());
        // act
        final HttpResponse<String> first = postForm(json, "first.txt", "first");
        final HttpResponse<String> second = postForm(json, "second.txt", "second");
        final HttpResponse<String> tooSmall = postForm(json, "small.txt", "12");
        final HttpResponse<String> tooLarge = postForm(json, "large.txt", "12345678901");
        // assert
        assertThat(first.statusCode()).isBetween(200, 204);
        assertThat(second.statusCode()).isBetween(200, 204);
        assertThat(tooSmall.statusCode()).isEqualTo(400);
        assertThat(tooLarge.statusCode()).isEqualTo(400);
        assertThat(call("GET", "/s3/download/scope-14/first.txt").body()).isEqualTo("first");
        assertThat(call("GET", "/s3/download/scope-14/second.txt").body()).isEqualTo("second");
        assertThat(call("HEAD", "/s3/head/scope-14/large.txt").statusCode()).isEqualTo(404);
    }

    @Test
    void objectIdsWithSubfoldersAreSupportedByAllEndpoints() throws Exception {
        // arrange
        final String id = "a/b.c/file 1.txt";
        final String urlId = id.replace(" ", "%20");
        // act
        final HttpResponse<String> upload = client.send(HttpRequest.newBuilder(uri("/s3/upload/scope-16/" + urlId))
            .header("Authorization", basic("user-a", "change-me")).header("Content-Type", "text/plain")
            .POST(BodyPublishers.ofString("content")).build(), BodyHandlers.ofString());
        final HttpResponse<String> download = call("GET", "/s3/download/scope-16/" + urlId + "?as-attachment=true");
        final HttpResponse<String> head = call("HEAD", "/s3/head/scope-16/" + urlId);
        final HttpResponse<String> listFolder = call("GET", "/s3/list/scope-16?prefix=a/");
        final HttpResponse<String> listOther = call("GET", "/s3/list/scope-16?prefix=b/");
        final String getUrl = extractUrl(call("GET", "/s3/pre-signed/scope-16/" + urlId).body());
        final HttpResponse<String> preSignedGet =
            client.send(HttpRequest.newBuilder(URI.create(getUrl)).GET().build(), BodyHandlers.ofString());
        final HttpResponse<String> batch = call("GET", "/s3/pre-signed-batch?n=1&scope=scope-16&prefix=a/");
        final HttpResponse<String> delete = call("DELETE", "/s3/delete/scope-16/" + urlId);
        final HttpResponse<String> headDeleted = call("HEAD", "/s3/head/scope-16/" + urlId);
        // assert
        assertThat(upload.statusCode()).isEqualTo(200);
        assertThat(upload.body()).contains("\"key\":\"scope-16/" + id + "\"")
            .contains("/s3/download/scope-16/" + urlId + "\"");
        assertThat(download.body()).isEqualTo("content");
        assertThat(download.headers().firstValue("Content-Disposition")).contains("attachment; filename=\"file 1.txt\"");
        assertThat(head.statusCode()).isEqualTo(200);
        assertThat(listFolder.body()).contains("scope-16/" + id);
        assertThat(listOther.body()).contains("\"keys\":[]");
        assertThat(preSignedGet.body()).isEqualTo("content");
        assertThat(batch.body()).contains("/scope-16/a/1?");
        assertThat(delete.statusCode()).isEqualTo(204);
        assertThat(headDeleted.statusCode()).isEqualTo(404);
    }

    @Test
    void formUploadsWithSubfoldersCanBeDownloaded() throws Exception {
        // arrange
        final JsonNode json = new ObjectMapper().readTree(postJson("/s3/pre-signed-post-with-wildcard",
            "{\"scope\": \"scope-17\", \"objectId\": \"path/${filename}\"}").body());
        final String multipart = "--" + BOUNDARY + "\r\nContent-Disposition: form-data; name=\"path/form.txt\"; filename=\"a.txt\"\r\n"
            + "Content-Type: text/plain\r\n\r\nform\r\n--" + BOUNDARY + "--\r\n";
        // act
        final HttpResponse<String> post = postForm(json, "post.txt", "post");
        final HttpResponse<String> multipartUpload = client.send(HttpRequest.newBuilder(uri("/s3/multipart-upload/scope-17"))
            .header("Authorization", basic("user-a", "change-me"))
            .header("Content-Type", "multipart/form-data; boundary=" + BOUNDARY)
            .POST(BodyPublishers.ofString(multipart)).build(), BodyHandlers.ofString());
        // assert
        assertThat(post.statusCode()).isBetween(200, 204);
        assertThat(multipartUpload.statusCode()).isEqualTo(200);
        assertThat(call("GET", "/s3/download/scope-17/path/post.txt").body()).isEqualTo("post");
        assertThat(call("GET", "/s3/download/scope-17/path/form.txt").body()).isEqualTo("form");
    }

    @Test
    void invalidPathsAreRejected() throws Exception {
        for (final String path : List.of("", "/", "/a/", "/a/b..c", "/a/b%40c", "/a%2Fb", "/$%7Bfilename%7D")) {
            // act
            final HttpResponse<String> response = call("GET", "/s3/download/scope-18" + path);
            // assert
            assertThat(response.statusCode()).as(path).isEqualTo(400);
        }
        assertThat(call("GET", "/s3/list/scope-18?prefix=a//").statusCode()).isEqualTo(400);
    }

    /** Such URLs are rejected by the firewall of Spring Security before the authentication, therefore 401. */
    @Test
    void notNormalizedUrlsAreRejected() throws Exception {
        // arrange
        putObject("scope-18", "a/b");
        for (final String path : List.of("/a//b", "//a/b", "/a/../a/b", "/a/./b")) {
            // act
            final HttpResponse<String> response = call("GET", "/s3/download/scope-18" + path);
            // assert
            assertThat(response.statusCode()).as(path).isEqualTo(401);
        }
    }

    @Test
    void manipulatedPreSignedRequestsAreRejected() throws Exception {
        // arrange
        final ObjectMapper mapper = new ObjectMapper();
        final String postJson = postJson("/s3/pre-signed-post-with-wildcard", "{\"scope\": \"scope-15\"}").body();
        final JsonNode manipulatedPost = mapper.readTree(postJson.replace("scope-15/${filename}", "other/${filename}"));
        final String putUrl = extractUrl(call("GET", "/s3/pre-signed/scope-15/a.txt?method=PUT").body());
        // act
        final HttpResponse<String> post = postForm(manipulatedPost, "a.txt", "content");
        final HttpResponse<String> put = client.send(
            HttpRequest.newBuilder(URI.create(putUrl.replace("/scope-15/a.txt", "/scope-15/b.txt")))
                .PUT(BodyPublishers.ofString("content")).build(), BodyHandlers.ofString());
        // assert
        assertThat(manipulatedPost.get("formFields").get("key").asString()).isEqualTo("other/${filename}");
        assertThat(post.statusCode()).isEqualTo(403);
        assertThat(put.statusCode()).isEqualTo(403);
        assertThat(call("HEAD", "/s3/head/scope-15/b.txt").statusCode()).isEqualTo(404);
    }

    @Test
    void preSignedPostWithWildcardContainsConditions() throws Exception {
        // arrange
        final String request = """
            {"scope": "uploads", "objectId": "a-${filename}", "contentType": "text/plain", "validitySeconds": 60,
             "conditions": [["starts-with", "$key", "uploads/"], ["content-length-range", 1, 1000000],
                            ["eq", "$x-amz-meta-a", "1"], {"x-amz-meta-b": "2"}]}""";
        // act
        final HttpResponse<String> response = postJson("/s3/pre-signed-post-with-wildcard", request);
        final JsonNode json = new ObjectMapper().readTree(response.body());
        // assert
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(json.get("method").asString()).isEqualTo("POST");
        assertThat(json.get("formFields").get("key").asString()).isEqualTo("uploads/a-${filename}");
        assertThat(json.get("formFields").get("Content-Type").asString()).isEqualTo("text/plain");
        assertThat(new String(Base64.getDecoder().decode(json.get("formFields").get("policy").asString()), StandardCharsets.UTF_8))
            .contains("[\"starts-with\",\"$key\",\"uploads/a-\"]")
            .endsWith("[\"starts-with\",\"$key\",\"uploads/\"],[\"content-length-range\",1,1000000],"
                + "{\"x-amz-meta-a\":\"1\"},{\"x-amz-meta-b\":\"2\"}]}");
    }

    @Test
    void preSignedPostWithWildcardHasDefaults() throws Exception {
        // act
        final HttpResponse<String> response = postJson("/s3/pre-signed-post-with-wildcard", "{\"scope\": \"uploads\"}");
        // assert
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(new ObjectMapper().readTree(response.body()).get("formFields").get("key").asString())
            .isEqualTo("uploads/${filename}");
    }

    @Test
    void preSignedPostWithWildcardRejectsInvalidRequests() throws Exception {
        for (final String json : List.of(
            "{}",
            "{\"scope\": \"${filename}\"}",
            "{\"scope\": \"s\", \"objectId\": \"a//${filename}\"}",
            "{\"scope\": \"s\", \"objectId\": \"/${filename}\"}",
            "{\"scope\": \"s\", \"objectId\": \"a/../${filename}\"}",
            "{\"scope\": \"s/t\"}",
            "{\"scope\": \"s\", \"objectId\": \"${other}\"}",
            "{\"scope\": \"s\", \"validitySeconds\": 0}",
            "{\"scope\": \"s\", \"validitySeconds\": 9223372036854775807}",
            "{\"scope\": \"s\", \"conditions:\": []}",
            "{\"scope\": \"s\", \"conditions\": [null]}",
            "{\"scope\": \"s\", \"conditions\": [[\"unknown\", \"$key\", \"a\"]]}",
            "{\"scope\": \"s\", \"conditions\": [[\"starts-with\", \"key\", \"a\"]]}",
            "{\"scope\": \"s\", \"conditions\": [[\"content-length-range\", 1]]}",
            "{\"scope\": \"s\", \"conditions\": [[\"content-length-range\", 2, 1]]}",
            "{\"scope\": \"s\", \"conditions\": [[\"content-length-range\", 1, 1.5]]}")) {
            // act
            final HttpResponse<String> response = postJson("/s3/pre-signed-post-with-wildcard", json);
            // assert
            assertThat(response.statusCode()).as(json).isEqualTo(400);
        }
    }

    @Test
    void preSignedBatchWithDefaultsCreatesUsablePutUrls() throws Exception {
        // act
        final HttpResponse<String> response = call("GET", "/s3/pre-signed-batch");
        final JsonNode json = new ObjectMapper().readTree(response.body());
        final HttpResponse<String> put = client.send(
            HttpRequest.newBuilder(URI.create(json.get(99).get("url").asString()))
                .PUT(BodyPublishers.ofString("batch")).build(), BodyHandlers.ofString());
        // assert
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.headers().firstValue("generation-time-in-ms"))
            .hasValueSatisfying(v -> assertThat(Double.parseDouble(v)).isPositive());
        assertThat(json.isArray()).isTrue();
        assertThat(json.valueStream().map(r -> r.get("url").asString())).hasSize(100).doesNotHaveDuplicates();
        assertThat(json.valueStream().map(r -> r.get("method").asString())).containsOnly("PUT");
        assertThat(put.statusCode()).isEqualTo(200);
        assertThat(call("GET", "/s3/download/batch/object-100").body()).isEqualTo("batch");
    }

    @Test
    void preSignedBatchSupportsAllVariants() throws Exception {
        // act
        final JsonNode get = new ObjectMapper().readTree(call("GET",
            "/s3/pre-signed-batch?n=2&method=GET&scope=scope-13&prefix=a-&validity-seconds=60&cache-control-seconds=30").body());
        final JsonNode post = new ObjectMapper().readTree(call("GET",
            "/s3/pre-signed-batch?n=3&method=POST&scope=scope-13&content-type=text/plain").body());
        // assert
        assertThat(get.size()).isEqualTo(2);
        assertThat(get.get(1).get("url").asString())
            .contains("/scope-13/a-2?", "X-Amz-Expires=60", "response-cache-control=max-age%3D30");
        assertThat(post.size()).isEqualTo(3);
        assertThat(post.get(2).get("formFields").get("key").asString()).isEqualTo("scope-13/object-3");
        assertThat(post.get(2).get("formFields").get("Content-Type").asString()).isEqualTo("text/plain");
    }

    @Test
    void preSignedBatchRejectsInvalidParameters() throws Exception {
        for (final String query : List.of("n=0", "n=10001", "method=DELETE", "scope=a..b", "prefix=a%2F%2Fb", "prefix=%2Fa",
            "validity-seconds=0", "validity-seconds=604801")) {
            // act
            final HttpResponse<String> response = call("GET", "/s3/pre-signed-batch?" + query);
            // assert
            assertThat(response.statusCode()).as(query).isEqualTo(400);
        }
    }

    @Test
    void preSignedUrlRequiresAuthentication() throws Exception {
        // act
        final HttpResponse<String> response = client.send(
            HttpRequest.newBuilder(uri("/s3/pre-signed/scope-11/x.txt")).GET().build(), BodyHandlers.ofString());
        // assert
        assertThat(response.statusCode()).isEqualTo(401);
    }

    private static String extractUrl(final String json) {
        final String marker = "\"url\":\"";
        final int start = json.indexOf(marker) + marker.length();
        return json.substring(start, json.indexOf('"', start)).replace("\\u0026", "&");
    }
}
