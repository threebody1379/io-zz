// 商品附件（goods_attachment）类型定义
// 附件直接归属某个对象（ref_type + ref_id），不单独建关联表；
// 由 SPU / SKU / 分类各自的 upsert 维护（attachments 字段），本文件仅提供共享类型。
import type { EnableStatus } from '../common';

/** 归属对象类型（与后端 RefTypeEnum 对应） */
export type GoodsAttachmentRefType = 'SPU' | 'SKU' | 'CATEGORY';

/** 文件类型（与后端 Attachment.FileTypeEnum 对应） */
export type GoodsAttachmentFileType = 'IMAGE' | 'VIDEO';

/**
 * 商品附件（来自 goods_attachment，仅展示用）
 * @description 上传的图片 / 视频等文件，直接归属某个对象（refType + refId）
 */
export interface GoodsAttachmentDTO {
  id?: number;
  /** 附件名称 */
  name?: string;
  /** 归属对象类型：SPU / SKU / CATEGORY */
  refType?: GoodsAttachmentRefType;
  /** 归属对象ID */
  refId?: number;
  /** 文件类型：IMAGE / VIDEO */
  fileType?: GoodsAttachmentFileType;
  /** 访问地址 */
  url?: string;
  /** 显示顺序（升序） */
  priority?: number;
  /** 状态（EnableEnum） */
  status?: EnableStatus;
}

/**
 * 附件录入项（写入 SPU / SKU / Category upsert 的 attachments）
 * @description ref_type / ref_id 由后端按所属对象设置，前端只传 name / fileType / url / priority。
 */
export interface GoodsAttachmentInput {
  /** 附件名称 */
  name?: string;
  /** 文件类型：IMAGE / VIDEO */
  fileType: GoodsAttachmentFileType;
  /** 访问地址（上传成功后回填） */
  url: string;
  /** 显示顺序（升序） */
  priority?: number;
}
