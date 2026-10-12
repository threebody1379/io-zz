package io.zz.support.common.web.context;

import io.zz.support.common.enums.OsEnum;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
public class ZzClient {
    String ip;
    OsEnum os;
}
