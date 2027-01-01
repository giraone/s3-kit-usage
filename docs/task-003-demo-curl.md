# Curl test for demo

Add curl tests to `src/test/curl` in [../s3-kit-usage](../../s3-kit-usage) that
test all endpoints. Provide some example files of different sizes and content types
in `src/test/curl/resources/` to be used for the tests.

Use a centralized shell script that can be used for other manual tests as well.
The script should be able to run the curl commands and check the results
and report success or failure.
