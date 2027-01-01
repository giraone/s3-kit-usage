# Demo Project using s3kit

## Goal

Create a Spring Boot demo project in [../s3-kit-usage](../../s3-kit-usage) that uses the new `s3kit` library to demonstrate its functionality and usage.

## API and Features

The demo project should expose a REST API with the following endpoints:

- "/s3/upload/{scope}/{objectId}" (POST): Accepts a file upload in a HTTP request body and stores it in S3 using the `S3Service` interface.
  The content type and content length should be derived from the HTTP request headers.
- "/s3/downlaod/{scope}/{objectId}" (GET): Downloads a file from S3 using the `S3Service` interface and returns it to the client in the HTTP response body.
- "/s3/multipart-upload/{scope}" (POST): Accept a "multipart/form-data" request with multiple files and uploads them to S3 using the `S3Service` interface.
  The `objectId` for each file should be derived from `"name"` parameter of the multipart request.
  The content type and content length should be derived from the multipart infos.

The two parameters `scope` and `objectId` are used to construct the S3 key as "{scope}/{objectId}".

### Bucket Mapping

The bucket should be derived from a *bucket mapper*.

### Bucket Generation

The necessary buckets (10 are enough) should be created automatically on startup of the service if they do not exist yet.

## More Details

- The endpoints should be secured with basic authentication (Spring Security).
- There should be two default users "user-a" and "user-b" with a default password "change-me".
- The application should be able to handle large file uploads and downloads without holding the entire file in memory.
- Write unit integration tests (`@SpringBootTest`) for the endpoints using JUnit 5 and
  Testcontainers with `adobe/s3mock:5.2.3` also for the demo project.
