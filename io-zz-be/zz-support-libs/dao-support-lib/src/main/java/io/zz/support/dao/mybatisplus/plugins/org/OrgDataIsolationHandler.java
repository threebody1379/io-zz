package io.zz.support.dao.mybatisplus.plugins.org;

import com.baomidou.mybatisplus.core.metadata.TableInfo;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.core.toolkit.CollectionUtils;
import com.baomidou.mybatisplus.extension.plugins.handler.MultiDataPermissionHandler;
import io.zz.support.common.isolation.DataIsolationContext;
import io.zz.support.common.isolation.OrgDataIsolation;
import io.zz.support.common.enums.DataScopeEnum;
import net.sf.jsqlparser.expression.Expression;
import net.sf.jsqlparser.expression.LongValue;
import net.sf.jsqlparser.expression.operators.relational.EqualsTo;
import net.sf.jsqlparser.expression.operators.relational.InExpression;
import net.sf.jsqlparser.expression.operators.relational.ParenthesedExpressionList;
import net.sf.jsqlparser.schema.Column;
import net.sf.jsqlparser.schema.Table;
import org.apache.commons.lang3.StringUtils;

import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiFunction;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * 数据权限(组织隔离)处理器: 从 {@link DataIsolationContext} 读取当前用户的数据范围, 为受控表追加行级
 * 过滤条件, 防止越权访问他人数据.
 *
 * <p>数据范围 -> 条件映射:
 * <pre>
 * ALL                    不过滤
 * ORG                    org_id = orgId(本部门数据)
 * SELF                   creator_id = accountId(仅本人创建, 不依赖 org_id)
 * ORG_AND_CHILD / CUSTOM org_id IN allowOrgIds(本部门及子部门 / 自定义范围)
 * </pre>
 * 受限范围但所需标识(accountId/orgId/allowOrgIds)缺失时, 生成恒 false 条件(列 = -1),
 * 宁可查不到也不允许越权读到他人数据.
 *
 * <p>受控表判定: 实体类含 {@code orgId} 字段(列名 {@code org_id})自动识别;
 * 未注册实体的表(如 XML 原生 SQL)通过 {@link #addOrgTables(Collection)} 显式注册.
 * SELF 过滤依赖 {@code creator_id} 列(实体继承 InsertEntity 基类, 必含 creatorId 字段).
 */
public class OrgDataIsolationHandler implements MultiDataPermissionHandler {

    private static final String ORG_ID_COLUMN = "org_id";
    private static final String ORG_ID_PROPERTY = "orgId";
    private static final String CREATOR_ID_COLUMN = "creator_id";

    /**
     * 数据范围 -> 过滤条件构造器, 以 lambda 分发, 避免 switch 散落各场景
     */
    private static final Map<DataScopeEnum, BiFunction<OrgDataIsolation, Table, Expression>> SCOPE_EXPRESSION =
            Map.of(DataScopeEnum.ORG, OrgDataIsolationHandler::equalsOrgId,
                    DataScopeEnum.SELF, OrgDataIsolationHandler::equalsCreatorId,
                    DataScopeEnum.ORG_AND_CHILD, OrgDataIsolationHandler::inVisibleOrgIds,
                    DataScopeEnum.CUSTOM, OrgDataIsolationHandler::inVisibleOrgIds);

    /**
     * 显式注册的受控表(未注册实体或实体无 orgId 字段但表确有 org_id 列)
     */
    private final Set<String> extraOrgTables = ConcurrentHashMap.newKeySet();

    /**
     * 受控表快照(实体自动扫描 + extraOrgTables 合并), 懒加载
     */
    private volatile Set<String> orgTableSnapshot;

    public OrgDataIsolationHandler() {
    }

    public OrgDataIsolationHandler(Collection<String> extraOrgTables) {
        addOrgTables(extraOrgTables);
    }

    /**
     * 显式注册需按 org_id 隔离的表(表名忽略大小写/反引号/库前缀)
     */
    public void addOrgTables(Collection<String> tableNames) {
        if (CollectionUtils.isEmpty(tableNames)) {
            return;
        }
        tableNames.stream()
                .filter(StringUtils::isNotBlank)
                .map(OrgDataIsolationHandler::normalizeTableName)
                .forEach(extraOrgTables::add);
        orgTableSnapshot = null;
    }

    @Override
    public Expression getSqlSegment(Table table, Expression where, String mappedStatementId) {
        OrgDataIsolation meta = DataIsolationContext.getOrg();
        // 无隔离上下文(登录/异步任务)、全部数据或表不在受控名单时不追加条件
        if (meta == null || meta.getDataScope() == null || meta.getDataScope() == DataScopeEnum.ALL || !isOrgTable(table)) {
            return null;
        }
        BiFunction<OrgDataIsolation, Table, Expression> builder = SCOPE_EXPRESSION.get(meta.getDataScope());
        return builder == null ? null : builder.apply(meta, table);
    }

    /**
     * org_id = 所属部门
     */
    private static Expression equalsOrgId(OrgDataIsolation meta, Table table) {
        Long orgId = meta.getOrgId();
        Column orgColumn = orgColumn(table);
        return orgId == null ? noneMatch(orgColumn) : new EqualsTo(orgColumn, new LongValue(orgId));
    }

    /**
     * creator_id = 本人, 直接看本人创建的数据, 无需判断组织
     */
    private static Expression equalsCreatorId(OrgDataIsolation meta, Table table) {
        Long accountId = meta.getAccountId();
        Column creatorColumn = creatorColumn(table);
        return accountId == null ? noneMatch(creatorColumn) : new EqualsTo(creatorColumn, new LongValue(accountId));
    }

    /**
     * org_id IN (可见部门: 本部门及子部门 / 自定义范围)
     */
    private static Expression inVisibleOrgIds(OrgDataIsolation meta, Table table) {
        Column orgColumn = orgColumn(table);
        if (CollectionUtils.isEmpty(meta.getAllowOrgIds())) {
            return noneMatch(orgColumn);
        }
        List<LongValue> visibleOrgIds = meta.getAllowOrgIds().stream()
                .filter(Objects::nonNull)
                .map(OrgDataIsolationHandler::longValue)
                .collect(Collectors.toList());
        return CollectionUtils.isEmpty(visibleOrgIds) ? noneMatch(orgColumn)
                : new InExpression(orgColumn, new ParenthesedExpressionList<>(visibleOrgIds));
    }

    private static LongValue longValue(Long orgId) {
        return new LongValue(orgId);
    }

    /**
     * 恒 false 条件: 隔离列非负数, 与 -1 比较恒不成立, 用于标识缺失时防越权/防全表扫描
     */
    private static Expression noneMatch(Column column) {
        return new EqualsTo(column, new LongValue(-1L));
    }

    private boolean isOrgTable(Table table) {
        String tableName = table.getName();
        return StringUtils.isNotBlank(tableName) && orgTables().contains(normalizeTableName(tableName));
    }

    /**
     * 受控表集合(懒加载): 扫描当前 SqlSessionFactory 已注册实体, 字段含 orgId(org_id 列)即视为受控表.
     * Mapper 注册发生在启动阶段, 首个 SQL 前快照即就绪, 无需每次遍历
     */
    private Set<String> orgTables() {
        Set<String> snapshot = orgTableSnapshot;
        if (snapshot == null) {
            synchronized (this) {
                snapshot = orgTableSnapshot;
                if (snapshot == null) {
                    snapshot = orgTableSnapshot = Collections.unmodifiableSet(Stream.concat(
                                    extraOrgTables.stream(),
                                    TableInfoHelper.getTableInfos().stream()
                                            .filter(OrgDataIsolationHandler::hasOrgIdColumn)
                                            .map(TableInfo::getTableName))
                            .map(OrgDataIsolationHandler::normalizeTableName)
                            .collect(Collectors.toSet()));
                }
            }
        }
        return snapshot;
    }

    private static boolean hasOrgIdColumn(TableInfo tableInfo) {
        return tableInfo.getFieldList().stream()
                .anyMatch(field -> ORG_ID_PROPERTY.equals(field.getProperty())
                        || ORG_ID_COLUMN.equalsIgnoreCase(field.getColumn()));
    }

    /**
     * 列引用: 表带别名时使用 别名.列名, 避免多表 join 列名歧义
     */
    private static Column column(Table table, String columnName) {
        String alias = table.getAlias() == null ? null : table.getAlias().getName();
        return StringUtils.isNotBlank(alias) ? new Column(alias + "." + columnName) : new Column(columnName);
    }

    private static Column orgColumn(Table table) {
        return column(table, ORG_ID_COLUMN);
    }

    private static Column creatorColumn(Table table) {
        return column(table, CREATOR_ID_COLUMN);
    }

    /**
     * 规范化表名: 去除空白与反引号、去掉库前缀、统一小写, 便于与快照匹配.
     * 注意: 不能用 StringUtils.substringAfterLast(name, "."), 分隔符不存在时它返回空串,
     * 会导致所有表名被归一成 "" 而互相误匹配(无 org_id 的表也被注入条件).
     */
    private static String normalizeTableName(String tableName) {
        String name = StringUtils.removeStart(StringUtils.removeEnd(tableName.trim(), "`"), "`");
        return name.substring(name.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
    }
}
