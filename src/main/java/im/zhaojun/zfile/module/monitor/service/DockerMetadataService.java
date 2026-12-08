package im.zhaojun.zfile.module.monitor.service;

import cn.hutool.cache.CacheUtil;
import cn.hutool.cache.impl.TimedCache;
import cn.hutool.core.exceptions.ExceptionUtil;
import cn.hutool.core.util.StrUtil;
import im.zhaojun.zfile.module.monitor.model.enums.DockerMetadataUnavailableReason;
import im.zhaojun.zfile.module.monitor.model.result.DockerMetadataResult;
import im.zhaojun.zfile.module.monitor.probe.DockerMetadataProbe;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * 缓存 Docker 元数据以减少 UDS 调用，并限制等待探针结果的时间。
 *
 * @author zhaojun
 */
@Slf4j
@Service
public class DockerMetadataService {

    /**
     * Docker 元数据探针软超时. 探针内部 UDS 读写最多等待 2 秒，外层多留 1 秒处理余量.
     */
    private static final long DOCKER_PROBE_TIMEOUT_MS = 3000;

    /**
     * Docker 元数据缓存过期时间（毫秒）.
     */
    private static final long DOCKER_META_TTL_MS = 30_000L;

    private static final String CACHE_KEY_DOCKER_META = "docker-meta";

    /**
     * Docker 元数据缓存，避免高频 UDS 调用.
     */
    private final TimedCache<String, DockerMetadataResult> dockerMetaCache =
            CacheUtil.newTimedCache(DOCKER_META_TTL_MS);

    private final DockerMetadataProbe dockerMetadataProbe;

    private final Executor probeExecutor;

    public DockerMetadataService(DockerMetadataProbe dockerMetadataProbe,
                                 @Qualifier("probeExecutor") Executor probeExecutor) {
        this.dockerMetadataProbe = dockerMetadataProbe;
        this.probeExecutor = probeExecutor;
    }

    /**
     * 获取 Docker 元数据，命中缓存时直接返回.
     *
     * @return  Docker 元数据结果
     */
    public DockerMetadataResult getDockerMetadata() {
        DockerMetadataResult cached = dockerMetaCache.get(CACHE_KEY_DOCKER_META, false);
        if (cached != null) {
            return cached;
        }
        DockerMetadataResult fresh = CompletableFuture
                .supplyAsync(dockerMetadataProbe::probe, probeExecutor)
                .orTimeout(DOCKER_PROBE_TIMEOUT_MS, TimeUnit.MILLISECONDS)
                .exceptionally(DockerMetadataService::toFailureResult)
                .join();
        dockerMetaCache.put(CACHE_KEY_DOCKER_META, fresh);
        return fresh;
    }

    /**
     * 将探针超时或异常转为查询失败结果，超时与其他异常分别给出原因。
     *
     * @param   ex
     *          探针 future 的异常，可能由 {@link CompletionException} 包装
     * @return  available 为 false 的结果
     */
    private static DockerMetadataResult toFailureResult(Throwable ex) {
        Throwable cause = ex instanceof CompletionException && ex.getCause() != null ? ex.getCause() : ex;
        if (cause instanceof TimeoutException) {
            log.warn("Docker 元数据探针 {} ms 内未返回", DOCKER_PROBE_TIMEOUT_MS);
            return DockerMetadataResult.unavailable(DockerMetadataUnavailableReason.QUERY_FAILED,
                    "探针超时", "Docker 元数据探针执行超时");
        }
        log.warn("Docker 元数据探针执行失败", cause);
        return DockerMetadataResult.unavailable(DockerMetadataUnavailableReason.QUERY_FAILED,
                StrUtil.maxLength(ExceptionUtil.getRootCauseMessage(cause), 200), null);
    }

}