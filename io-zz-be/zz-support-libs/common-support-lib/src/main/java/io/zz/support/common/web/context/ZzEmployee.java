package io.zz.support.common.web.context;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import io.zz.support.common.enums.DataScopeEnum;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;
import tools.jackson.core.JacksonException;
import tools.jackson.core.JsonGenerator;
import tools.jackson.core.JsonParser;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.SerializationContext;
import tools.jackson.databind.ValueDeserializer;
import tools.jackson.databind.ValueSerializer;
import tools.jackson.databind.annotation.JsonDeserialize;
import tools.jackson.databind.annotation.JsonSerialize;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.Base64;
import java.util.HashSet;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.zip.Deflater;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.InflaterInputStream;

/**
 * 企业内部员工领域数据（{@link io.zz.support.common.enums.DomainType#EMPLOYEE}）。
 * <p>仅企业内部员工账号携带组织与数据范围，字段平铺存入 {@link ZzAccount#getDomainData()}；
 * 会员等其它领域以各自的强类型对象存储，结构互不影响。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@JsonInclude(JsonInclude.Include.NON_NULL)
public class ZzEmployee {

    @JsonProperty("ds")
    private DataScopeEnum dataScope;

    @JsonProperty("oi")
    private Long orgId;

    @JsonProperty("on")
    private String orgName;

    /**
     * 可见机构 ID 集合。JSON 中不存数组，而是存 Deflate + Base64URL 压缩串：
     * {@code ~1 + base64url(deflate(writeInt(count), writeLong(id1 - 0), writeLong(id2 - id1), ...))}。
     * ID 升序去重后写成 long delta，再由 JDK Deflater 压缩，代码简单且连续 ID 压缩比极高。
     */
    @JsonProperty("ai")
    @JsonSerialize(using = CompactOrgIdsSerializer.class)
    @JsonDeserialize(using = CompactOrgIdsDeserializer.class)
    private Set<Long> allowOrgIds;

    public static class CompactOrgIdsSerializer extends ValueSerializer<Set<Long>> {
        @Override
        public void serialize(Set<Long> value, JsonGenerator gen, SerializationContext ctxt) throws JacksonException {
            if (value == null) {
                gen.writeNull();
                return;
            }
            gen.writeString(CompactOrgIdsCodec.encode(value));
        }
    }

    public static class CompactOrgIdsDeserializer extends ValueDeserializer<Set<Long>> {
        @Override
        public Set<Long> deserialize(JsonParser p, DeserializationContext ctxt) throws JacksonException {
            String encoded = p.getValueAsString();
            if (encoded == null) {
                return null;
            }
            try {
                return CompactOrgIdsCodec.decode(encoded);
            } catch (Exception e) {
                throw ctxt.weirdStringException(encoded, Set.class, e.getMessage());
            }
        }
    }

    private static final class CompactOrgIdsCodec {
        private static final String PREFIX = "~1";
        private static final int MAX_IDS = 100_000;
        private static final int MAX_RAW_BYTES = 1_000_000;

        private CompactOrgIdsCodec() {
        }

        private static String encode(Set<Long> ids) {
            TreeSet<Long> sorted = ids.stream()
                    .filter(Objects::nonNull)
                    .collect(Collectors.toCollection(TreeSet::new));

            ByteArrayOutputStream raw = new ByteArrayOutputStream();
            long prev = 0;
            try (DataOutputStream data = new DataOutputStream(raw)) {
                data.writeInt(sorted.size());
                for (Long id : sorted) {
                    if (id < 0) {
                        throw new IllegalArgumentException("allowOrgIds 不支持负数 ID: " + id);
                    }
                    long delta = id - prev;
                    if (delta < 0) {
                        throw new IllegalArgumentException("allowOrgIds ID 溢出: " + id);
                    }
                    data.writeLong(delta);
                    prev = id;
                }
            } catch (IOException e) {
                throw new IllegalStateException("allowOrgIds 编码失败", e);
            }

            ByteArrayOutputStream compressed = new ByteArrayOutputStream();
            try (Deflater deflater = new Deflater(Deflater.BEST_COMPRESSION);
                 DeflaterOutputStream out = new DeflaterOutputStream(compressed, deflater)) {
                out.write(raw.toByteArray());
            } catch (IOException e) {
                throw new IllegalStateException("allowOrgIds 压缩失败", e);
            }
            return PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(compressed.toByteArray());
        }

        private static Set<Long> decode(String encoded) {
            if (!encoded.startsWith(PREFIX)) {
                throw new IllegalArgumentException("allowOrgIds 压缩格式不正确");
            }
            byte[] compressed = Base64.getUrlDecoder().decode(encoded.substring(PREFIX.length()));

            ByteArrayOutputStream raw = new ByteArrayOutputStream();
            try (InflaterInputStream in = new InflaterInputStream(new ByteArrayInputStream(compressed))) {
                byte[] buffer = new byte[8192];
                int n;
                while ((n = in.read(buffer)) != -1) {
                    if (raw.size() + n > MAX_RAW_BYTES) {
                        throw new IllegalArgumentException("allowOrgIds 解压后过大");
                    }
                    raw.write(buffer, 0, n);
                }
            } catch (IOException e) {
                throw new IllegalArgumentException("allowOrgIds 解压失败", e);
            }

            try (DataInputStream data = new DataInputStream(new ByteArrayInputStream(raw.toByteArray()))) {
                int count = data.readInt();
                if (count < 0 || count > MAX_IDS) {
                    throw new IllegalArgumentException("allowOrgIds 数量超出限制: " + count);
                }
                Set<Long> ids = new HashSet<>(Math.max(16, Math.min(count, 4096)));
                long prev = 0;
                for (int i = 0; i < count; i++) {
                    long delta = data.readLong();
                    if (delta < 0 || prev + delta < prev) {
                        throw new IllegalArgumentException("allowOrgIds 压缩内容溢出");
                    }
                    prev += delta;
                    ids.add(prev);
                }
                if (data.available() != 0) {
                    throw new IllegalArgumentException("allowOrgIds 压缩内容存在多余字节");
                }
                return ids;
            } catch (IOException e) {
                throw new IllegalArgumentException("allowOrgIds 解码失败", e);
            }
        }
    }
}
