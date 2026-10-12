package io.zz.infra.job.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import com.baomidou.mybatisplus.spring.service.IService;
import io.zz.infra.job.entity.JobLog;
import io.zz.support.common.cloud.JobLogClient;
import io.zz.support.common.cloud.vo.JobLogVO.Status;
import io.zz.support.common.web.req.IPageReq;
import io.zz.support.dao.support.mysql.QueryWrapperHelper;
import io.zz.support.dao.support.mysql.SimpleStatHelper;
import io.zz.support.dao.support.wrapper.CriteriaField;
import io.zz.support.dao.support.wrapper.Operator;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 任务日志：上报写入（saveBatch）+ 管理端查询（page/list/detail）。
 * <p>
 * 日志只增不改，无 upsert、无变更事件。
 * 请求/返回模型一律定义在 Service 接口内部，Controller 只定义自己的 HTTP 请求体并 toReq() 转换。
 */
public interface JobLogService extends IService<JobLog> {

    IPage<JobLogDTO> page(PageReq pageReq);

    List<JobLogDTO> list(ListReq listReq);

    /**
     * 聚合统计：条件与列表一致，另带 SimpleStatHelper.StatReq 描述统计项/分组
     */
    List<Map<String, Object>> stat(StatReq statReq);

    JobLogClient.GetPreviousContextResp getPreviousContext(String servername, String handler);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ListReq {
        // 同名等值(EQ)查询不加注解
        Long id;
        // 属性名 ids ≠ 列名 id，必须显式映射；集合默认 IN
        @CriteriaField(field = "id", operator = Operator.IN)
        Set<Long> ids;
        String serverName;
        String traceId;
        String name;
        // name 模糊查询：独立属性 + 映射真实列名
        @CriteriaField(field = "name", operator = Operator.LIKE)
        String nameLike;
        String handler;
        Status status;

        // 开始时间范围（start_time between from~to）
        @CriteriaField(field = "start_time", operator = Operator.GE)
        LocalDateTime startTimeFrom;
        @CriteriaField(field = "start_time", operator = Operator.LE)
        LocalDateTime startTimeTo;

        // 非数据库字段必须 ignore，否则会被拼进 SQL
        @CriteriaField(ignore = true)
        Integer limitSize;
        @CriteriaField(ignore = true)
        List<SFunction<JobLog, Long>> orderByAsc;

        public QueryWrapper<JobLog> toQueryWrapper() {
            return QueryWrapperHelper.fromBean(this, JobLog.class);
        }
    }

    @Data
    class PageReq extends ListReq implements IPageReq {
        @CriteriaField(ignore = true)
        Integer page;
        @CriteriaField(ignore = true)
        Integer pageSize;
        @CriteriaField(ignore = true)
        List<String> sort;
    }

    /**
     * 统计条件继承 ListReq（统计条件与列表条件一致），只多一个统计描述
     */
    @Data
    class StatReq extends ListReq {
        @CriteriaField(ignore = true)
        SimpleStatHelper.StatReq stat;
    }

    @Data
    @SuperBuilder
    //XXX 一定要写 @NoArgsConstructor，避免反序列化失败
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class JobLogDTO extends JobLog {
    }
}
