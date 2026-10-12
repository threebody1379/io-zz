package io.zz.support.dao.support.mysql;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import io.zz.support.common.json.JsonUtil;
import io.zz.support.dao.support.mysql.SimpleStatHelper.GroupField;
import io.zz.support.dao.support.mysql.SimpleStatHelper.StatReq;
import io.zz.support.dao.support.mysql.SimpleStatHelper.StatReqItem;
import io.zz.support.dao.support.mysql.SimpleStatHelper.StatType;
import lombok.Data;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SimpleStatHelperTest {

    @BeforeAll
    static void initTableInfo() {
        MybatisConfiguration configuration = new MybatisConfiguration();
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(configuration, "test"), StatDemo.class);
    }

    @Test
    void shouldBuildAggregateSelectWithoutGroupBy() {
        QueryWrapper<StatDemo> wrapper = new QueryWrapper<>();
        StatReq statReq = StatReq.builder()
                .items(List.of(
                        StatReqItem.builder().field("id").statType(StatType.COUNT).distinct(true).build(),
                        StatReqItem.builder().field("amount").statType(StatType.SUM).build(),
                        StatReqItem.builder().field("createTime").statType(StatType.MAX).alias("lastTime").build()))
                .build();

        List<String> aliases = SimpleStatHelper.assembleStatWrapper(StatDemo.class, wrapper, statReq);

        assertEquals(List.of("count_id", "sum_amount", "lastTime"), aliases);
        assertEquals("count(distinct `id`) AS `count_id`,sum(`amount`) AS `sum_amount`,"
                + "max(`create_time`) AS `lastTime`", wrapper.getSqlSelect());
        assertFalse(wrapper.getSqlSegment().contains("GROUP BY"));
        assertFalse(wrapper.getSqlSegment().contains("limit"));
    }

    @Test
    void shouldBuildGroupByAndDefaultLimit() {
        QueryWrapper<StatDemo> wrapper = new QueryWrapper<>();
        wrapper.eq("status", "1");
        StatReq statReq = StatReq.builder()
                .items(List.of(
                        StatReqItem.builder().field("id").statType(StatType.COUNT).build(),
                        StatReqItem.builder().field("name").statType(StatType.GROUP_CONCAT).separator(";").build()))
                .groupByFields(List.of(GroupField.of("status")))
                .build();

        List<String> aliases = SimpleStatHelper.assembleStatWrapper(StatDemo.class, wrapper, statReq);

        assertEquals(List.of("status", "count_id", "group_concat_name"), aliases);
        assertEquals("`status` AS `status`,count(`id`) AS `count_id`,"
                + "group_concat(`name` separator ';') AS `group_concat_name`", wrapper.getSqlSelect());
        assertTrue(wrapper.getSqlSegment().contains("GROUP BY `status`"));
        assertTrue(wrapper.getSqlSegment().endsWith("limit 1000"));
    }

    @Test
    void shouldSupportCountAllAndCustomLimit() {
        QueryWrapper<StatDemo> wrapper = new QueryWrapper<>();
        StatReq statReq = StatReq.builder()
                .items(List.of(StatReqItem.builder().field("*").statType(StatType.COUNT).build()))
                .groupByFields(List.of(GroupField.of("status")))
                .limit(10)
                .build();

        List<String> aliases = SimpleStatHelper.assembleStatWrapper(StatDemo.class, wrapper, statReq);

        assertEquals(List.of("status", "count"), aliases);
        assertEquals("`status` AS `status`,count(*) AS `count`", wrapper.getSqlSelect());
        assertTrue(wrapper.getSqlSegment().endsWith("limit 10"));
    }

    @Test
    void shouldSupportGroupByCustomFunction() {
        QueryWrapper<StatDemo> wrapper = new QueryWrapper<>();
        StatReq statReq = StatReq.builder()
                .items(List.of(StatReqItem.builder().field("id").statType(StatType.COUNT).build()))
                .groupByFields(List.of(GroupField.of("status"),
                        GroupField.builder().field("createTime").function("date").alias("day").build()))
                .build();

        List<String> aliases = SimpleStatHelper.assembleStatWrapper(StatDemo.class, wrapper, statReq);

        assertEquals(List.of("status", "day", "count_id"), aliases);
        assertEquals("`status` AS `status`,date(`create_time`) AS `day`,count(`id`) AS `count_id`",
                wrapper.getSqlSelect());
        assertTrue(wrapper.getSqlSegment().contains("GROUP BY `status`,date(`create_time`)"));
    }

    @Test
    void shouldSupportGroupByFunctionTemplateAndDefaultAlias() {
        QueryWrapper<StatDemo> wrapper = new QueryWrapper<>();
        StatReq statReq = StatReq.builder()
                .items(List.of(StatReqItem.builder().field("id").statType(StatType.COUNT).build()))
                .groupByFields(List.of(GroupField.of("createTime", "date_format(%s,'%Y-%m')")))
                .build();

        List<String> aliases = SimpleStatHelper.assembleStatWrapper(StatDemo.class, wrapper, statReq);

        assertEquals(List.of("createTime", "count_id"), aliases);
        assertEquals("date_format(`create_time`,'%Y-%m') AS `createTime`,count(`id`) AS `count_id`",
                wrapper.getSqlSelect());
        assertTrue(wrapper.getSqlSegment().contains("GROUP BY date_format(`create_time`,'%Y-%m')"));
    }

    @Test
    void shouldSupportAdhocStatFunction() {
        QueryWrapper<StatDemo> wrapper = new QueryWrapper<>();
        StatReq statReq = StatReq.builder()
                .items(List.of(StatReqItem.builder().field("createTime").statType(StatType.ADHOC)
                                .function("date").build(),
                        StatReqItem.builder().field("amount").statType(StatType.SUM)
                                .function("ifnull(%s,0)").build()))
                .build();

        List<String> aliases = SimpleStatHelper.assembleStatWrapper(StatDemo.class, wrapper, statReq);

        assertEquals(List.of("date_createTime", "sum_amount"), aliases);
        assertEquals("date(`create_time`) AS `date_createTime`,sum(ifnull(`amount`,0)) AS `sum_amount`",
                wrapper.getSqlSelect());
    }

    @Test
    void shouldRejectIllegalFunction() {
        QueryWrapper<StatDemo> wrapper = new QueryWrapper<>();
        List<StatReq> illegalReqs = List.of(
                // 函数里夹带语句
                StatReq.builder().items(List.of(StatReqItem.builder().field("id").statType(StatType.ADHOC)
                        .function("date(`id`);drop table t_stat_demo").build())).build(),
                // 模板里夹带条件
                StatReq.builder().items(List.of(StatReqItem.builder().field("amount").statType(StatType.SUM)
                        .function("%s = 1 or 1").build())).build(),
                // 分组函数里夹带语句
                StatReq.builder().items(List.of(StatReqItem.builder().field("id").statType(StatType.COUNT).build()))
                        .groupByFields(List.of(GroupField.of("status", "date(`status`);drop table t_stat_demo")))
                        .build());

        illegalReqs.forEach(req -> assertThrows(RuntimeException.class,
                () -> SimpleStatHelper.assembleStatWrapper(StatDemo.class, wrapper, req)));
    }

    @Test
    void shouldDeserializeGroupByFieldsFromStringOrObject() {
        StatReq fromString = JsonUtil.toObject(
                "{\"items\":[{\"statType\":\"COUNT\",\"field\":\"id\"}],\"groupByFields\":[\"status\"]}", StatReq.class);
        StatReq fromObject = JsonUtil.toObject(
                "{\"items\":[{\"statType\":\"COUNT\",\"field\":\"id\"}],"
                        + "\"groupByFields\":[{\"field\":\"createTime\",\"function\":\"date\",\"alias\":\"day\"}]}",
                StatReq.class);

        assertEquals("status", fromString.getGroupByFields().getFirst().getField());
        assertEquals("createTime", fromObject.getGroupByFields().getFirst().getField());
        assertEquals("date", fromObject.getGroupByFields().getFirst().getFunction());
        assertEquals("day", fromObject.getGroupByFields().getFirst().getAlias());
    }

    @Test
    void shouldDispatchToSimpleStatWhenNoGroupByFields() {
        StatReq statReq = StatReq.builder()
                .items(List.of(StatReqItem.builder().field("id").statType(StatType.COUNT).build()))
                .build();

        List<Map<String, Object>> rows = SimpleStatHelper.stat(
                fakeMapper(List.of(Map.of("count_id", 5L))), new QueryWrapper<>(), statReq);

        assertEquals(List.of(Map.of("count_id", 5L)), rows);
    }

    @Test
    void shouldDispatchToSimpleStatGroupWhenGroupByFieldsExists() {
        StatReq statReq = StatReq.builder()
                .items(List.of(StatReqItem.builder().field("id").statType(StatType.COUNT).build()))
                .groupByFields(List.of(GroupField.of("status")))
                .build();
        List<Map<String, Object>> dbRows = List.of(Map.of("status", "1", "count_id", 5L));

        List<Map<String, Object>> rows = SimpleStatHelper.stat(fakeMapper(dbRows), new QueryWrapper<>(), statReq);

        assertEquals(dbRows, rows);
    }

    @Test
    void shouldReturnEmptyListWhenNoGroupAndNoRow() {
        StatReq statReq = StatReq.builder()
                .items(List.of(StatReqItem.builder().field("id").statType(StatType.COUNT).build()))
                .build();

        List<Map<String, Object>> rows = SimpleStatHelper.stat(fakeMapper(List.of()), new QueryWrapper<>(), statReq);

        assertTrue(rows.isEmpty());
    }

    @SuppressWarnings("unchecked")
    private static BaseMapper<StatDemo> fakeMapper(List<Map<String, Object>> rows) {
        return (BaseMapper<StatDemo>) Proxy.newProxyInstance(SimpleStatHelperTest.class.getClassLoader(),
                new Class[]{BaseMapper.class},
                (proxy, method, args) -> "selectMaps".equals(method.getName()) ? rows : null);
    }

    @Data
    @TableName("t_stat_demo")
    static class StatDemo {
        @TableId
        private Long id;
        private String name;
        private String status;
        private BigDecimal amount;
        private LocalDateTime createTime;
    }
}
