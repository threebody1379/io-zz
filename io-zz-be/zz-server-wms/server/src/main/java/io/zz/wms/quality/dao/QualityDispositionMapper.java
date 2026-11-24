package io.zz.wms.quality.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.zz.wms.quality.domain.QualityDisposition;
import org.apache.ibatis.annotations.Mapper;

/** 不合格处置记录单表 CRUD 直接用 BaseMapper，不写 XML。 */
@Mapper
public interface QualityDispositionMapper extends BaseMapper<QualityDisposition> {
}
