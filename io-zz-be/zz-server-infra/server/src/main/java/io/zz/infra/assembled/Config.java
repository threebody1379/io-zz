package io.zz.infra.assembled;

import io.zz.infra.config.service.ConfigService;
import io.zz.infra.dts.entity.DtsTask;
import io.zz.infra.dts.service.DtsTaskService;
import io.zz.infra.job.entity.JobLog;
import io.zz.infra.job.service.JobLogService;
import io.zz.infra.oplog.entity.Oplog;
import io.zz.infra.oplog.service.OplogService;
import io.zz.infra.oss.api.OssApi;
import io.zz.infra.oss.service.OssService;
import io.zz.infra.seqno.SeqnoApi;
import io.zz.infra.seqno.service.SeqnoSceneService;
import io.zz.support.cloud.clients.impl.ConfigClientImpl;
import io.zz.support.cloud.clients.impl.DtsTaskClientImpl;
import io.zz.support.cloud.clients.impl.JobLogClientImpl;
import io.zz.support.cloud.clients.impl.OplogClientImpl;
import io.zz.support.cloud.clients.impl.OssClientImpl;
import io.zz.support.cloud.clients.impl.SeqnoClientImpl;
import io.zz.support.cloud.config.CloudProperties;
import io.zz.support.common.cloud.ConfigClient;
import io.zz.support.common.cloud.DtsTaskClient;
import io.zz.support.common.cloud.JobLogClient;
import io.zz.support.common.cloud.OplogClient;
import io.zz.support.common.cloud.OssClient;
import io.zz.support.common.cloud.SeqnoClient;
import io.zz.support.common.cloud.vo.JobLogVO;
import io.zz.support.common.context.AppRuntime;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.context.ZzContext;
import io.zz.support.common.web.context.ZzAccount;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.stream.Collectors;

@Slf4j
@Configuration
public class Config {

    @Bean(destroyMethod = "shutdownNow", name = "io-zz-support-cloud-scheduled-thread")
    ScheduledThreadPoolExecutor cloudScheduledExecutor() {
        return new ScheduledThreadPoolExecutor(1, runnable -> {
            Thread thread = new Thread(runnable, "io-zz-support-cloud-scheduled-thread");
            thread.setDaemon(true);
            return thread;
        });
    }

    @Bean
    public OplogClient oplogClient(ScheduledThreadPoolExecutor cloudScheduledExecutor,
                                   OplogService oplogService,
                                   AppRuntime appRuntime) {
        return OplogClientImpl.builder()
                .executor(cloudScheduledExecutor)
                .consumer(logs -> {
                    try {
                        List<Oplog> list = logs.stream()
                                .map(e -> Oplog.builder()
                                        .serverName(appRuntime.getServername())
                                        .traceId(e.getTraceId())
                                        .name(e.getName())
                                        .handler(e.getHandler())
                                        .url(e.getUrl())
                                        .ip(e.getIp()).req(e.getReq())
                                        .resp(e.getResp()).opTime(e.getOpTime())
                                        .timeCost(e.getTimeCost())
                                        .tenantId(e.getTenantId())
                                        .creatorId(e.getOperatorId())
                                        .creator(e.getOperatorName())
                                        .opTime(e.getOpTime())
                                        .build())
                                .collect(Collectors.toList());
                        oplogService.saveBatch(list);
                    } catch (Exception ex) {
                        log.info("保存oplog失败", ex);
                    }
                })
                .build();
    }

    @Bean
    public ConfigClient configDict(ScheduledThreadPoolExecutor executor, ConfigService configService, AppRuntime appRuntime) {
        return ConfigClientImpl.builder()
                .executor(executor)
                .supplier(version -> configService.getIfChanged(appRuntime.getServername(), version))
                .build();
    }

    @Bean
    public JobLogClient jobLogClient(ScheduledThreadPoolExecutor cloudScheduledExecutor,
                                     JobLogService jobLogService,
                                     AppRuntime appRuntime) {
        return JobLogClientImpl.builder()
                .executor(cloudScheduledExecutor)
                .jobLogFunction(new JobLogClient.JobLogFunction() {
                    @Override
                    public void consume(List<JobLogVO> logs) {
                        try {
                            List<JobLog> list = logs.stream()
                                    .map(e -> JobLog.builder()
                                            .serverName(appRuntime.getServername())
                                            .traceId(e.getTraceId())
                                            .name(e.getName())
                                            .handler(e.getHandler())
                                            .status(e.getStatus())
                                            .context(e.getContext())
                                            .result(e.getResult())
                                            .startTime(e.getStartTime())
                                            .endTime(e.getEndTime())
                                            .errorMsg(e.getErrorMsg())
                                            .build())
                                    .collect(Collectors.toList());
                            jobLogService.saveBatch(list);
                        } catch (Exception ex) {
                            log.info("保存jobLog失败", ex);
                        }
                    }

                    @Override
                    public JobLogClient.GetPreviousContextResp getPreviousContext(String handler) {
                        return jobLogService.getPreviousContext(appRuntime.getServername(), handler);
                    }
                })
                .build();
    }

    /**
     * 上传下载中心任务客户端：infra 内部直接走 {@link DtsTaskService} 落库（server-to-server 无 HTTP 自调用）。
     * <p>
     * 逻辑与 {@code DtsTaskController#upsert} 对齐：{@code DtsTaskClient.submit/success/fail} 收敛为统一的
     * {@link DtsTaskClient.DtsTaskConsumer#upsert}，来源服务名取当前服务名，操作人取当前登录上下文（无则系统）。
     */
    @Bean
    public DtsTaskClient dtsTaskClient(DtsTaskService dtsTaskService, AppRuntime appRuntime) {
        DtsTaskClient.DtsTaskConsumer consumer = req -> {
            DtsTask dtsTask = DtsTask.builder()
                    .id(req.getId())
                    .servername(appRuntime.getServername())
                    .scene(req.getScene())
                    .type(req.getType() == null ? null : DtsTask.Type.valueOf(req.getType().name()))
                    .status(req.getStatus() == null ? null : DtsTask.Status.valueOf(req.getStatus().name()))
                    .filename(req.getFilename())
                    .url(req.getUrl())
                    .failMsg(req.getFailMsg())
                    .rowCount(req.getRowCount())
                    .endTime(req.getEndTime())
                    .build();
            DtsTaskService.UpsertDTO dto = dtsTaskService.upsert(DtsTaskService.UpsertReq.builder()
                    .dtsTask(dtsTask)
                    .operator(ZzContext.getAccountOpt().map(ZzAccount::toOperator).orElse(WebOperator.SYS))
                    .build());
            return dto.getDtsTask().getId();
        };
        return new DtsTaskClientImpl(consumer);
    }

    /**
     * 对象存储客户端：infra 内部直接走 {@link OssService#putStreamObject} 上传落库（无 HTTP 自调用）。
     * <p>
     * 逻辑与 {@code OssController#putByteObject} 对齐：桶别名 / providerType 不传（由服务端按默认策略选桶），
     * needPreviewUrl 固定 false，操作人取当前登录上下文（无则系统）；返回落库后的文件信息。
     */
    @Bean
    public OssClient ossClient(OssService ossService) {
        OssClient.OssConsumer consumer = req -> {
            OssApi.UploadByteReq byteReq = OssApi.UploadByteReq.builder()
                    .bytes(req.getBytes())
                    .fileName(req.getFileName())
                    .contentType(req.getContentType())
                    .fileSize(req.getFileSize())
                    .bucketAlias(null)
                    .providerType(null)
                    .needPreviewUrl(false)
                    .bizType(req.getBizType())
                    .bizNo(req.getBizNo())
                    .build();
            OssApi.UploadResp resp = ossService.putStreamObject(byteReq,
                    ZzContext.getAccountOpt().map(ZzAccount::toOperator).orElse(WebOperator.SYS));
            return OssClient.UploadResp.builder()
                    .bucketAlias(resp.getBucketAlias())
                    .fileKey(resp.getFileKey())
                    .url(resp.getUrl())
                    .previewUrl(resp.getPreviewUrl())
                    .md5(resp.getMd5())
                    .build();
        };
        return new OssClientImpl(consumer);
    }

    /**
     * 发号器客户端：infra 内部直接走 {@link SeqnoSceneService#generate} 批量发号（无 HTTP 自调用）。
     * <p>
     * 逻辑与 {@code SeqnoController#generate} 对齐：操作人取当前登录上下文（无则系统），调用方服务名取当前服务名
     * （等价于 HTTP 自调用时 {@code RequestHeaderInterceptor} 写入的 Zz-Servername，用于场景 owner 白名单校验）。
     * 仅替换 {@link SeqnoClient.BatchSupplier} 的传输层，仍由 {@link SeqnoClientImpl} 保留批量取号、本地缓存与后台补充；
     * 本 Bean 会让 {@code CloudConfig} 里 {@code @ConditionalOnMissingBean(SeqnoClient.class)} 的 HTTP 版本不再注册。
     */
    @Bean
    public SeqnoClient seqnoClient(ScheduledThreadPoolExecutor cloudScheduledExecutor,
                                   SeqnoSceneService seqnoSceneService,
                                   CloudProperties cloudProperties,
                                   AppRuntime appRuntime) {
        SeqnoClient.BatchSupplier supplier = (sceneCode, count, params) -> {
            SeqnoApi.GenerateResp resp = seqnoSceneService.generate(SeqnoApi.GenerateReq.builder()
                            .sceneCode(sceneCode)
                            .count(count)
                            .params(params)
                            .build(),
                    ZzContext.getAccountOpt().map(ZzAccount::toOperator).orElse(WebOperator.SYS),
                    appRuntime.getServername());
            return SeqnoClient.GenerateResp.builder()
                    .sceneCode(resp.getSceneCode())
                    .seqValue(resp.getSeqValue())
                    .bizDate(resp.getBizDate())
                    .codes(resp.getCodes())
                    .build();
        };
        CloudProperties.Endpoint endpoint = cloudProperties.getEndpoints()
                .getOrDefault(CloudProperties.EndpointType.seqno, CloudProperties.EndpointType.seqno.getDefaultEndpoint());
        return SeqnoClientImpl.builder()
                .endpoint(endpoint)
                .executor(cloudScheduledExecutor)
                .supplier(supplier)
                .build();
    }
}
