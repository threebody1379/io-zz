package io.zz.report.def.service;

import io.zz.report.def.entity.ReportCategory;
import io.zz.report.def.entity.ReportDataSource;
import io.zz.report.def.entity.ReportDataset;
import io.zz.report.def.entity.ReportDef;
import org.mapstruct.AfterMapping;
import org.mapstruct.BeanMapping;
import org.mapstruct.Builder;
import org.mapstruct.Mapper;
import org.mapstruct.MappingTarget;

/**
 * 报表域（def 包）统一转换器：报表定义、JDBC 数据源、动态报表分类的 Entity → DTO 映射集中在此。
 * <p>
 * 命名带业务前缀，避免与其它模块的 BeanConverterImpl 生成同名 Spring Bean。
 * <p>
 * 必须禁用 builder 模式：各 XxxDTO 带 @SuperBuilder，MapStruct 1.6 默认会探测 builder() 并采用
 * builder 模式生成映射，字段会被静默跳过（见 docs/vibe/rules/be/zz-pitfalls.mdc 第 1 条）；
 * 改用无参构造 + setter 后可正常映射。
 */
@Mapper(componentModel = "spring", implementationName = "ReportBeanConverterImpl")
public interface ReportBeanConverter {

    @BeanMapping(builder = @Builder(disableBuilder = true))
    ReportDefService.ReportDefDTO fromReportDef(ReportDef reportDef);

    @BeanMapping(builder = @Builder(disableBuilder = true))
    ReportDatasetService.ReportDatasetDTO fromDataset(ReportDataset dataset);

    @BeanMapping(builder = @Builder(disableBuilder = true))
    ReportDataSourceService.ReportDataSourceDTO fromDataSource(ReportDataSource dataSource);

    /**
     * 数据源接口一律不返回密码（包括打码值），避免前端把打码串当成新密码回写；
     * 需要修改密码时重新输入即可，未填写则保留原密码。
     */
    @AfterMapping
    default void hidePassword(@MappingTarget ReportDataSourceService.ReportDataSourceDTO dto) {
        dto.setPassword(null);
    }

    @BeanMapping(builder = @Builder(disableBuilder = true))
    ReportCategoryService.ReportCategoryDTO fromCategory(ReportCategory category);

    @BeanMapping(builder = @Builder(disableBuilder = true))
    ReportCategoryService.ReportCategoryTreeNodeDTO categoryToTreeNode(ReportCategory category);
}
