package io.zz.support.excel.exportor;

import com.alibaba.excel.support.ExcelTypeEnum;
import com.google.common.io.Files;
import io.zz.support.common.exception.Zssert;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.apache.commons.lang3.BooleanUtils;
import org.apache.commons.lang3.StringUtils;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Optional;

public interface ExporterBuilder {

    /**
     * 装配并校验导出元数据，返回构建器自身
     */
    Exporter build(ExportMeta meta);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ExportMeta {
        private static final DateTimeFormatter DATE_TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");
        String scene;
        String filename;
        ExcelTypeEnum type;
        Boolean appendTimeToFilename;
        List<ExportSheetMeta> metas;


        public ExcelTypeEnum getType() {
            return Optional.ofNullable(type).orElse(ExcelTypeEnum.XLSX);
        }

        /**
         * 解析最终文件名：当 {@code fillFilenameDateTime} 为 true 时，去掉原扩展名后在末尾拼接
         * 时间(yyyyMMddHHmmss)与按 {@code type} 追加的后缀（XLS->.xls，其余->.xlsx）；否则原样返回。
         */
        public String getFilename() {
            String name = Files.getNameWithoutExtension(filename);
            String middle = BooleanUtils.isTrue(appendTimeToFilename)
                    ? "_" + DATE_TIME_FORMATTER.format(LocalDateTime.now())
                    : StringUtils.EMPTY;

            // 取 getType() 而不是裸字段：type 未显式配置时按默认 XLSX 兜底
            return String.format("%s%s%s", name, middle, getType().getValue());
        }

        public void check() {
            Zssert.checkStringNotEmpty(scene, "场景不能为空");
            Zssert.checkStringNotEmpty(filename, "文件名不能为空");
            Zssert.checkNotEmpty(metas, "导出元数据不能为空");
            metas.forEach(ExportSheetMeta::check);
            Zssert.isTrue(metas.stream().map(ExportSheetMeta::getSheetName)
                    .distinct().count() == metas.size(), "SheetName不能重复");
        }
    }
}
