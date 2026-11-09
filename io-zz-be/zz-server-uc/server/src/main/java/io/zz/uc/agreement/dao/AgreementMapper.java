package io.zz.uc.agreement.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.zz.uc.agreement.entity.Agreement;
import org.apache.ibatis.annotations.Mapper;

/**
 * 用户协议 Mapper：单表 CRUD 直接用 BaseMapper，不写 XML。
 */
@Mapper
public interface AgreementMapper extends BaseMapper<Agreement> {
}
