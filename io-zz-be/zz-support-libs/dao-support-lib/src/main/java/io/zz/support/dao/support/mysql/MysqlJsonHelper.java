package io.zz.support.dao.support.mysql;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.google.common.base.Joiner;
import com.google.common.base.Preconditions;
import com.google.common.base.Splitter;
import com.google.common.collect.Lists;
import io.zz.support.common.json.JsonUtil;
import lombok.NonNull;
import lombok.experimental.UtilityClass;
import org.apache.commons.lang3.StringUtils;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 一个 mysql 的 json 操作 helper，方便构建 json 操作sql
 */
@UtilityClass
public class MysqlJsonHelper {

    /**
     * 构建 json 更新sql。支持嵌套内容的更新。
     * mysql 的 json_set 需要嵌套的路径中对象存在，否则更新失败。
     * https://stackoverflow.com/questions/40896920/mysql-json-set-cant-insert-into-column-with-null-value5-7
     * <p>
     * String sql = MysqlJsonHelper.buildJsonSetSql("ext",
     * ImmutableMap.of("test2.test4.test5", "100", "test2.test3", "55", "test2.test4.test6", "999"));
     * 产生结果：
     * ext = COALESCE(ext, JSON_OBJECT()),
     * ext = JSON_SET(ext, '$.test2', IFNULL(ext->'$.test2',JSON_OBJECT())),
     * ext = JSON_SET(ext, '$.test2.test4', IFNULL(ext->'$.test2.test4',JSON_OBJECT())),
     * ext = JSON_SET(ext, '$.test2.test4.test5', '100'),
     * ext = JSON_SET(ext, '$.test2.test3', '55'),
     * ext = JSON_SET(ext, '$.test2.test4.test6', '999')
     *
     * @return json_set sql 语句
     */
    public String buildJsonSetSql(@NonNull String colName, @NonNull Map<String, Object> values) {
        Preconditions.checkArgument(!values.isEmpty());

        return values.entrySet().stream().flatMap(e -> {
            List<String> nodes = Splitter.on(".").splitToList(e.getKey());
            List<String> sqls = Lists.newArrayList();
            String jsonPath = "$";
            // json_set 不支持上级节点是null，这里需要产生 sql 来初始化上级节点。
            sqls.add(String.format("%s = COALESCE(%s, JSON_OBJECT())", colName, colName));
            for (int i = 0; i < nodes.size() - 1; i++) {
                jsonPath = Joiner.on(".").join(jsonPath, nodes.get(i));
                String sql = String.format("%s = JSON_SET(%s, '%s', IFNULL(%s,JSON_OBJECT()))", colName, colName, jsonPath, buildJsonField(colName, jsonPath));
                sqls.add(sql);
            }
            String sqlValue = String.format("%s = JSON_SET(%s, '%s', %s)", colName, colName, "$." + e.getKey(),
                    (e.getValue() instanceof String) ? "'" + e.getValue() + "'" : e.getValue());
            sqls.add(sqlValue);
            return sqls.stream();
        }).distinct().collect(Collectors.joining(",\n"));
    }

    public String buildJsonField(@NonNull String colName, @NonNull String path) {
        Preconditions.checkArgument(StringUtils.isNotBlank(colName));
        Preconditions.checkArgument(StringUtils.isNotBlank(path));

        return String.format("%s->'%s'", colName, (path.startsWith("$") ? path : "$." + path));
    }

    /**
     * mysql 暂不支持JSON IN 查询
     * 这里把 in 转换成 or 查询。
     * //https://dev.mysql.com/doc/refman/5.7/en/json.html#json-comparison
     */
    public <T> QueryWrapper<T> buildJsonIn(@NonNull QueryWrapper<T> wrapper, @NonNull String colName, @NonNull String path, @NonNull Collection values) {
        Preconditions.checkArgument(StringUtils.isNotBlank(colName));
        Preconditions.checkArgument(StringUtils.isNotBlank(path));

        wrapper.and(w -> values.forEach(value -> {
            w.or().apply(buildJsonField(colName, path) + "={0}", value);
        }));

        return wrapper;
    }

    /**
     * mysql 暂不支持JSON ARRAY 的 IN 查询
     * 这里把 in 转换成 or 查询。
     * //https://dev.mysql.com/doc/refman/5.7/en/json.html#json-comparison
     */
    public <T> QueryWrapper<T> buildJsonContains(@NonNull QueryWrapper<T> wrapper, @NonNull String colName, @NonNull String path, @NonNull Collection values) {
        Preconditions.checkArgument(StringUtils.isNotBlank(colName));
        Preconditions.checkArgument(StringUtils.isNotBlank(path));

        String normalizedPath = (path.startsWith("$") ? path : "$." + path);
        wrapper.and(w -> values.forEach(value -> {
            String sql = String.format("JSON_CONTAINS(%s, '%s', '%s')", colName,
                    // XXX Long类型可能会被序列化为带引号的字符串(为了兼容前端)，因此Long类型不使用json来序列化
                    (value instanceof Long) ? value : JsonUtil.toJsonString(value), normalizedPath);
            w.or().apply(sql);
        }));

        return wrapper;
    }
}
