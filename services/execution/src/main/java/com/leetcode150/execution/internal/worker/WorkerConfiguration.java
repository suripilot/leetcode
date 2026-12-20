package com.leetcode150.execution.internal.worker;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

import com.github.dockerjava.api.DockerClient;
import com.github.dockerjava.core.DefaultDockerClientConfig;
import com.github.dockerjava.core.DockerClientImpl;
import com.github.dockerjava.transport.DockerHttpClient;
import com.github.dockerjava.zerodep.ZerodepDockerHttpClient;

/**
 * Worker-profile wiring (brief P4, decision D3): binds
 * {@link ExecutionProperties} and registers the {@link DockerClient} bean
 * that {@link SandboxRunner} drives. The API container (no {@code worker}
 * profile) never loads this configuration and never sees the Docker socket
 * (decision D8).
 */
@Profile("worker")
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(ExecutionProperties.class)
public class WorkerConfiguration {

    /**
     * Docker daemon client over the socket mounted into the worker container
     * only. {@link DefaultDockerClientConfig} resolves the host from
     * {@code DOCKER_HOST} (unix socket by default inside the Linux worker
     * container); the named-pipe fallback below exists so integration tests
     * running on a Windows host reach Docker Desktop when {@code DOCKER_HOST}
     * is unset — it never triggers inside the container.
     */
    @Bean
    public DockerClient dockerClient() {
        DefaultDockerClientConfig.Builder builder = DefaultDockerClientConfig.createDefaultConfigBuilder();
        if (System.getenv("DOCKER_HOST") == null && isWindows()) {
            builder.withDockerHost("npipe:////./pipe/docker_engine");
        }
        DefaultDockerClientConfig config = builder.build();
        // docker-java >= 3.4 removed DockerCmdExecFactory: the transport is now
        // an explicit DockerHttpClient handed to the two-arg getInstance. The
        // single-arg variant leaves it null and every command NPEs.
        DockerHttpClient httpClient = new ZerodepDockerHttpClient.Builder()
                .dockerHost(config.getDockerHost())
                .sslConfig(config.getSSLConfig())
                .build();
        return DockerClientImpl.getInstance(config, httpClient);
    }

    private static boolean isWindows() {
        return System.getProperty("os.name", "").toLowerCase().contains("windows");
    }
}
