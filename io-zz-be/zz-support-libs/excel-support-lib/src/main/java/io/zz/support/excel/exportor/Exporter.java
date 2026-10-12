package io.zz.support.excel.exportor;

import java.io.OutputStream;

public interface Exporter {

    /**
     * 异步导出：向 DTS 提交导出任务、后台生成文件并上传 OSS，成功后回写下载地址与行数。
     *
     * @return DTS 任务 id，调用方可凭此轮询任务状态 / 下载地址
     */
    Long exportAsync();

    void exportSync(OutputStream outputStream);

}
