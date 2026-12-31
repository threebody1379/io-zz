package io.zz.sns.im.entity.content;

import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;

/** 语音消息内容：时长为秒 */
@Data
@EqualsAndHashCode(callSuper = true)
@NoArgsConstructor
@AllArgsConstructor
public class AudioContent extends FileContent {

    /** 语音时长（秒），必须大于 0 */
    private Integer duration;

    @Override
    public void check() {
        super.check();
        Zssert.isTrue(duration != null && duration > 0,
                ResultCode.INVALID_PARAMS, "语音消息缺少时长");
    }
}
