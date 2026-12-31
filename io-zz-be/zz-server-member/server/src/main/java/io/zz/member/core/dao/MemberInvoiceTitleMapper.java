package io.zz.member.core.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.zz.member.core.entity.MemberInvoiceTitle;
import org.apache.ibatis.annotations.Mapper;

/**
 * 单表 CRUD 直接用 BaseMapper 自带方法，不要写 XML。
 */
@Mapper
public interface MemberInvoiceTitleMapper extends BaseMapper<MemberInvoiceTitle> {
}
