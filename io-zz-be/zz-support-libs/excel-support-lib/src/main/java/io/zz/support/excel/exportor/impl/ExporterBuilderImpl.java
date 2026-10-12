package io.zz.support.excel.exportor.impl;

import io.zz.support.common.cloud.DtsTaskClient;
import io.zz.support.common.cloud.OssClient;
import io.zz.support.excel.exportor.Exporter;
import io.zz.support.excel.exportor.ExporterBuilder;

import java.util.concurrent.Executor;

public class ExporterBuilderImpl implements ExporterBuilder {

    private final OssClient ossClient;
    private final DtsTaskClient dtsClient;
    private final Executor executor;

    public ExporterBuilderImpl() {
        this(null, null, null);
    }

    public ExporterBuilderImpl(OssClient ossClient, DtsTaskClient dtsClient) {
        this(ossClient, dtsClient, null);
    }

    public ExporterBuilderImpl(OssClient ossClient, DtsTaskClient dtsClient, Executor executor) {
        this.ossClient = ossClient;
        this.dtsClient = dtsClient;
        // 未指定时退化为同步执行（同一线程），保证不阻塞启动且行为可预期
        this.executor = executor != null ? executor : command -> command.run();
    }

    @Override
    public Exporter build(ExportMeta meta) {
        meta.check();
        return ExporterImpl.builder()
                .exportMeta(meta)
                .ossClient(ossClient)
                .dtsClient(dtsClient)
                .executor(executor)
                .build();
    }
}
