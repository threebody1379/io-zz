package io.zz.iam.agreement.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.zz.iam.agreement.entity.AgreementSignRecord;
import org.apache.ibatis.annotations.Mapper;

/**
 * 用户协议签署记录 Mapper：单表 CRUD 直接用 BaseMapper，不写 XML。
 */
@Mapper
public interface AgreementSignRecordMapper extends BaseMapper<AgreementSignRecord> {
}
