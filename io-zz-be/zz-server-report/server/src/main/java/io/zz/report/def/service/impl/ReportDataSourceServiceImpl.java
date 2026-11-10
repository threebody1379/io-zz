package io.zz.report.def.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.report.def.support.DataSourceTestResult;
import io.zz.report.def.support.JdbcConnectionTester;
import io.zz.report.def.support.SplConfigManager;
import io.zz.report.def.dao.ReportDataSourceMapper;
import io.zz.report.def.entity.DataSourceType;
import io.zz.report.def.entity.ReportDataSource;
import io.zz.report.def.service.ReportBeanConverter;
import io.zz.report.def.service.ReportDataSourceService;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.EntityColumnUtils;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import io.zz.support.dao.support.mysql.SimpleStatHelper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

@Slf4j
@Service
@RequiredArgsConstructor
public class ReportDataSourceServiceImpl extends ServiceImpl<ReportDataSourceMapper, ReportDataSource>
        implements ReportDataSourceService {

    private static final Pattern CODE_PATTERN = Pattern.compile("[A-Za-z0-9_-]{1,64}");

    private final ReportBeanConverter beanConverter;
    private final JdbcConnectionTester connectionTester;
    private final SplConfigManager splConfigManager;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        ReportDataSource dataSource = req.getDataSource();
        Zssert.checkNonNull(dataSource, "数据源不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");
        Zssert.checkStringNotEmpty(dataSource.getCode(), "数据源编码不能为空");
        Zssert.checkStringMatch(dataSource.getCode(), CODE_PATTERN,
                "数据源编码只能包含字母、数字、下划线、中划线，长度 1~64");
        Zssert.checkNonNull(dataSource.getType(), "数据源类型不能为空");

        dataSource.setCode(dataSource.getCode().trim());
        // 前端密码留空表示不修改；新增时留空表示无密码
        if (StringUtils.isEmpty(dataSource.getPassword())) {
            dataSource.setPassword(null);
        }
        dataSource.setJdbcUrl(resolveJdbcUrl(dataSource));
        dataSource.setDriverClass(resolveDriverClass(dataSource));

        if (dataSource.getId() == null) {
            Zssert.checkStringNotEmpty(dataSource.getJdbcUrl(),
                    "JDBC URL 不能为空：请直接填写 jdbcUrl，或填写 type + host + databaseName 由系统拼接");
            Zssert.checkStringNotEmpty(dataSource.getDriverClass(),
                    "JDBC 驱动类不能为空：OTHER 类型必须显式填写 driverClass");
            Zssert.check(count(Wrappers.<ReportDataSource>lambdaQuery()
                            .eq(ReportDataSource::getCode, dataSource.getCode())) == 0,
                    ResultCode.INVALID_PARAMS, "数据源编码[{}]已存在", dataSource.getCode());
            if (dataSource.getStatus() == null) {
                dataSource.setStatus(EnableEnum.ENABLE);
            }
            dataSource.setCreator(req.getOperator().getOperatorName());
            dataSource.setCreatorId(req.getOperator().getOperatorId());
            dataSource.setModifier(req.getOperator().getOperatorName());
            dataSource.setModifierId(req.getOperator().getOperatorId());
            save(dataSource);
        } else {
            Zssert.check(count(Wrappers.<ReportDataSource>lambdaQuery()
                            .eq(ReportDataSource::getCode, dataSource.getCode())
                            .ne(ReportDataSource::getId, dataSource.getId())) == 0,
                    ResultCode.INVALID_PARAMS, "数据源编码[{}]已存在", dataSource.getCode());
            // 密码只能通过 password 字段修改，禁止用 updateNullFields 置空
            Zssert.check(req.getUpdateNullFields() == null
                            || !req.getUpdateNullFields().contains("password"),
                    ResultCode.INVALID_PARAMS, "密码不支持显式置空，请直接传入新密码");

            // XXX: 当 update 中除 id 外其他字段都是 null 时，会出现 sql 异常，需要避免这种情况
            boolean nonNullContent = MybatisPlusHelper.nonNullContent(dataSource, "id");
            dataSource.setModifier(req.getOperator().getOperatorName());
            dataSource.setModifierId(req.getOperator().getOperatorId());
            if (nonNullContent) {
                updateById(dataSource);
            }
            if (!CollectionUtils.isEmpty(req.getUpdateNullFields())) {
                UpdateWrapper<ReportDataSource> nullUpdater = Wrappers.<ReportDataSource>update()
                        .eq("id", dataSource.getId());
                req.getUpdateNullFields().forEach(field -> nullUpdater
                        .set(EntityColumnUtils.columnOf(ReportDataSource.class, field), null));
                update(nullUpdater);
            }
        }

        // 数据源变更后让 SPL 配置立即失效，下次执行前重新生成
        splConfigManager.invalidate();

        ReportDataSourceDTO upserted = list(ListReq.builder().id(dataSource.getId()).build())
                .stream().findFirst().orElseThrow(ResultCode.INVALID_PARAMS::toException);
        return UpsertDTO.builder().dataSource(upserted).build();
    }

    @Override
    public DataSourceTestResult testConnection(TestConnectionReq req) {
        Zssert.checkNonNull(req, "连接测试请求不能为空");
        ReportDataSource saved = Optional.ofNullable(req.getId())
                .map(this::getById)
                .orElse(null);
        Zssert.check(req.getId() == null || saved != null,
                ResultCode.ENTITY_NOT_FOUND, "数据源不存在");

        DataSourceType type = req.getType() != null
                ? req.getType()
                : Optional.ofNullable(saved).map(ReportDataSource::getType).orElse(null);
        Zssert.checkNonNull(type, "数据源类型不能为空");

        String jdbcUrl = StringUtils.firstNonBlank(req.getJdbcUrl(),
                Optional.ofNullable(saved).map(ReportDataSource::getJdbcUrl).orElse(null));
        if (StringUtils.isBlank(jdbcUrl)) {
            String host = StringUtils.firstNonBlank(req.getHost(),
                    Optional.ofNullable(saved).map(ReportDataSource::getHost).orElse(null));
            Integer port = Optional.ofNullable(req.getPort())
                    .orElseGet(() -> Optional.ofNullable(saved).map(ReportDataSource::getPort).orElse(null));
            String databaseName = StringUtils.firstNonBlank(req.getDatabaseName(),
                    Optional.ofNullable(saved).map(ReportDataSource::getDatabaseName).orElse(null));
            jdbcUrl = type.buildJdbcUrl(host, port, databaseName);
        }
        Zssert.checkStringNotEmpty(jdbcUrl,
                "JDBC URL 不能为空：请直接填写 jdbcUrl，或填写 type + host + databaseName");

        String driverClass = StringUtils.firstNonBlank(req.getDriverClass(),
                Optional.ofNullable(saved).map(ReportDataSource::getDriverClass).orElse(null),
                type.getDriverClass());
        Zssert.checkStringNotEmpty(driverClass, "JDBC 驱动类不能为空");

        String username = req.getUsername() != null
                ? req.getUsername()
                : Optional.ofNullable(saved).map(ReportDataSource::getUsername).orElse(null);
        String password = req.getPassword() != null
                ? req.getPassword()
                : Optional.ofNullable(saved).map(ReportDataSource::getPassword).orElse(null);
        String testQuery = StringUtils.firstNonBlank(req.getTestQuery(),
                Optional.ofNullable(saved).map(ReportDataSource::getTestQuery).orElse(null),
                type.getTestQuery());

        return connectionTester.test(driverClass, jdbcUrl, username, password, testQuery);
    }

    @Override
    public IPage<ReportDataSourceDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        QueryWrapper<ReportDataSource> wrapper = req.toQueryWrapper();
        IPage<ReportDataSource> page = page(PageConverter.toMybatis(req, ReportDataSource.class), wrapper);
        return page.convert(beanConverter::fromDataSource);
    }

    @Override
    public List<ReportDataSourceDTO> list(ListReq req) {
        QueryWrapper<ReportDataSource> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));
        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(e -> wrapper.lambda().orderByAsc(e));
        }
        return list(wrapper).stream().map(beanConverter::fromDataSource).toList();
    }

    /**
     * 聚合统计：只读，不发事件、不带操作人。
     */
    @Override
    public List<Map<String, Object>> stat(StatReq req) {
        return SimpleStatHelper.stat(ReportDataSource.class, baseMapper, req.toQueryWrapper(), req.getStat());
    }

    private String resolveJdbcUrl(ReportDataSource dataSource) {
        if (StringUtils.isNotBlank(dataSource.getJdbcUrl())) {
            return dataSource.getJdbcUrl().trim();
        }
        if (dataSource.getType() == null) {
            return null;
        }
        return dataSource.getType().buildJdbcUrl(dataSource.getHost(), dataSource.getPort(),
                dataSource.getDatabaseName());
    }

    private String resolveDriverClass(ReportDataSource dataSource) {
        if (StringUtils.isNotBlank(dataSource.getDriverClass())) {
            return dataSource.getDriverClass().trim();
        }
        return dataSource.getType() == null ? null : dataSource.getType().getDriverClass();
    }
}
