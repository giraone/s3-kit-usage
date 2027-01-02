package com.giraone.s3kit.demo;

import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.utility.DockerImageName;

/**
 * Creates RustFS containers for the S3 integration tests. RustFS verifies also signatures and POST policies.
 */
public final class RustFsTestContainer {

    public static final String ACCESS_KEY = "testAccessKey";
    public static final String SECRET_KEY = "testSecretKey";

    private static final int HTTP_PORT = 9000;
    private static final DockerImageName IMAGE = DockerImageName.parse("docker.io/rustfs/rustfs:1.1.0");

    private RustFsTestContainer() {
    }

    /**
     * Creates a container with a mapped HTTP port and waits for RustFS to become ready.
     */
    public static GenericContainer<?> create() {
        return new GenericContainer<>(IMAGE)
            .withEnv("RUSTFS_ADDRESS", "0.0.0.0:" + HTTP_PORT)
            .withEnv("RUSTFS_ACCESS_KEY", ACCESS_KEY)
            .withEnv("RUSTFS_SECRET_KEY", SECRET_KEY)
            .withExposedPorts(HTTP_PORT)
            .waitingFor(Wait.forHttp("/health/ready").forPort(HTTP_PORT).forStatusCode(200));
    }

    /**
     * Returns the reachable HTTP endpoint for the given running container.
     */
    public static String endpoint(final GenericContainer<?> container) {
        return "http://" + container.getHost() + ":" + container.getMappedPort(HTTP_PORT);
    }
}
