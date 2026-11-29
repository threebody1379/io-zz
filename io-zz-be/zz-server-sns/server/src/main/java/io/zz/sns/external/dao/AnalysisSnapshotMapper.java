package io.zz.sns.external.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.zz.sns.external.entity.AnalysisSnapshot;
import org.apache.ibatis.annotations.Mapper;

/**
 * SNS 分析快照 append-only 单表查询，直接复用 BaseMapper，不写 XML。
 */
@Mapper
public interface AnalysisSnapshotMapper extends BaseMapper<AnalysisSnapshot> {
}
