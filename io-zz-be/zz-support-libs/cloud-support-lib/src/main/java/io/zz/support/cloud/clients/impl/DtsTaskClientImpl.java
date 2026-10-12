package io.zz.support.cloud.clients.impl;

import io.zz.support.common.cloud.DtsTaskClient;
import io.zz.support.common.cloud.DtsTaskClient.DtsTaskConsumer;
import io.zz.support.common.cloud.DtsTaskClient.FailReq;
import io.zz.support.common.cloud.DtsTaskClient.SubmitReq;
import io.zz.support.common.cloud.DtsTaskClient.SuccessReq;
import io.zz.support.common.context.AppRuntime;

import java.time.LocalDateTime;

/**
 * 上传下载中心任务的默认实现：把 submit / success / fail 收敛成统一的
 * {@link DtsTaskConsumer#upsert} 写入请求（transport 由 CloudConfig 注入，
 * 实际走 {@code lb://infra-server/dts-task/upsert}）。
 * <ul>
 *     <li>{@link #submit} 创建任务（状态 PROCESSING），返回 server 生成的主键；</li>
 *     <li>{@link #success} / {@link #fail} 带主键回写终态与耗时 / 行数 / 失败原因。</li>
 * </ul>
 * servername 缺省取当前服务的 {@link AppRuntime#getServername()}。
 */
public class DtsTaskClientImpl implements DtsTaskClient {
    private final DtsTaskConsumer dtsTaskConsumer;

    public DtsTaskClientImpl(DtsTaskConsumer dtsTaskConsumer) {
        this.dtsTaskConsumer = dtsTaskConsumer;
    }

    @Override
    public Long submit(SubmitReq req) {
        DtsTaskConsumer.UpsertReq upsertReq = DtsTaskConsumer.UpsertReq.builder()
                .scene(req.getScene())
                .type(req.getType())
                .filename(req.getFilename())
                .url(req.getUrl())
                .status(DtsTaskConsumer.Status.PROCESSING)
                .build();
        return dtsTaskConsumer.upsert(upsertReq);
    }

    @Override
    public void success(SuccessReq req) {
        DtsTaskConsumer.UpsertReq upsertReq = DtsTaskConsumer.UpsertReq.builder()
                .id(req.getId())
                .url(req.getUrl())
                .rowCount(req.getRowCount())
                .status(DtsTaskConsumer.Status.SUCCESS)
                .endTime(LocalDateTime.now())
                .build();
        dtsTaskConsumer.upsert(upsertReq);
    }

    @Override
    public void fail(FailReq req) {
        DtsTaskConsumer.UpsertReq upsertReq = DtsTaskConsumer.UpsertReq.builder()
                .id(req.getId())
                .failMsg(req.getFailMsg())
                .status(DtsTaskConsumer.Status.FAIL)
                .endTime(LocalDateTime.now())
                .build();
        dtsTaskConsumer.upsert(upsertReq);
    }
}
