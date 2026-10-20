package io.zz.flow.template.deploy;

import io.zz.support.common.exception.ResultCode;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.transform.OutputKeys;
import javax.xml.transform.Transformer;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;
import java.io.StringReader;
import java.io.StringWriter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * BPMN XML 清洗器：移除悬空引用，避免引擎校验失败。
 * <p>
 * 设计器删除节点后可能残留 sourceRef / targetRef 指向已删除元素的 sequenceFlow
 * （这类连线没有 DI，画布上不可见），部署时 Flowable 校验会报
 * {@code IDREF 'xxx' 没有 ID/IDREF 绑定}。清洗规则：
 * <ol>
 * 1. 删除 sourceRef / targetRef 指向不存在元素的 sequenceFlow；</ol>
 * <ol>2. 删除元素下引用了不存在连线的 incoming / outgoing 子节点；</ol>
 * <ol>3. 删除 bpmnElement 指向已删除元素的 BPMNEdge / BPMNShape（保持 DI 与语义一致）。</ol>
 */
@Slf4j
@Component
public class BpmnXmlSanitizer {

    private static final String TAG_SEQUENCE_FLOW = "sequenceFlow";
    private static final String TAG_INCOMING = "incoming";
    private static final String TAG_OUTGOING = "outgoing";
    private static final String TAG_BPMN_EDGE = "BPMNEdge";
    private static final String TAG_BPMN_SHAPE = "BPMNShape";
    private static final String ATTR_BPMN_ELEMENT = "bpmnElement";

    /**
     * 清洗 BPMN XML。
     *
     * @param xml 原始 XML
     * @return 清洗结果（内容 + 是否变更 + 被移除的连线ID）
     */
    public SanitizeResult sanitize(String xml) {
        Document document = parse(xml);

        // 1. 全量 id 索引
        Map<String, Element> byId = indexById(document);

        // 2. 悬空连线：sourceRef / targetRef 指向不存在的元素
        List<String> removedFlows = new ArrayList<>();
        for (Element flow : elementsByTag(document, TAG_SEQUENCE_FLOW)) {
            if (!exists(byId, flow.getAttribute("sourceRef"))
                    || !exists(byId, flow.getAttribute("targetRef"))) {
                removedFlows.add(flow.getAttribute("id"));
                remove(flow);
            }
        }

        if (removedFlows.isEmpty()) {
            return new SanitizeResult(xml, false, List.of());
        }

        // 3. 清理 incoming / outgoing 中对已移除连线的引用
        Set<String> flowIds = idsOf(document, TAG_SEQUENCE_FLOW);
        for (Element element : elements(document)) {
            for (Element child : children(element)) {
                String tag = localName(child);
                if (!TAG_INCOMING.equals(tag) && !TAG_OUTGOING.equals(tag)) {
                    continue;
                }
                String reference = child.getTextContent();
                if (reference != null && !flowIds.contains(reference.trim())) {
                    remove(child);
                }
            }
        }

        // 4. 清理指向已删除元素的图形引用（DI）
        Map<String, Element> remaining = indexById(document);
        for (Element element : elements(document)) {
            String tag = localName(element);
            if (!TAG_BPMN_EDGE.equals(tag) && !TAG_BPMN_SHAPE.equals(tag)) {
                continue;
            }
            String target = element.getAttribute(ATTR_BPMN_ELEMENT);
            if (!exists(remaining, target)) {
                remove(element);
            }
        }

        String sanitized = serialize(document);
        log.warn("BPMN XML 存在悬空引用，已自动清理连线: {}", removedFlows);
        return new SanitizeResult(sanitized, true, removedFlows);
    }

    /** 解析 XML（禁用外部实体，未做业务校验） */
    private Document parse(String xml) {
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setNamespaceAware(true);
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            factory.setExpandEntityReferences(false);
            DocumentBuilder builder = factory.newDocumentBuilder();
            return builder.parse(new org.xml.sax.InputSource(new StringReader(xml)));
        } catch (Exception e) {
            throw ResultCode.INVALID_PARAMS.toException("流程定义XML格式错误：{}", e.getMessage());
        }
    }

    /** 序列化回字符串 */
    private String serialize(Document document) {
        try {
            Transformer transformer = TransformerFactory.newInstance().newTransformer();
            transformer.setOutputProperty(OutputKeys.ENCODING, "UTF-8");
            transformer.setOutputProperty(OutputKeys.INDENT, "no");
            document.setXmlStandalone(true);
            StringWriter writer = new StringWriter();
            transformer.transform(new DOMSource(document), new StreamResult(writer));
            return writer.toString();
        } catch (Exception e) {
            throw ResultCode.INVALID_PARAMS.toException("流程定义XML处理失败：{}", e.getMessage());
        }
    }

    private static Map<String, Element> indexById(Document document) {
        Map<String, Element> byId = new LinkedHashMap<>();
        for (Element element : elements(document)) {
            String id = element.getAttribute("id");
            if (id != null && !id.isBlank()) {
                byId.putIfAbsent(id, element);
            }
        }
        return byId;
    }

    private static Set<String> idsOf(Document document, String tag) {
        Set<String> ids = new LinkedHashSet<>();
        for (Element element : elementsByTag(document, tag)) {
            String id = element.getAttribute("id");
            if (id != null && !id.isBlank()) {
                ids.add(id);
            }
        }
        return ids;
    }

    private static boolean exists(Map<String, Element> byId, String id) {
        return id != null && !id.isBlank() && byId.containsKey(id);
    }

    private static void remove(Node node) {
        Node parent = node.getParentNode();
        if (parent != null) {
            parent.removeChild(node);
        }
    }

    private static List<Element> elements(Document document) {
        List<Element> list = new ArrayList<>();
        NodeList nodes = document.getElementsByTagName("*");
        for (int i = 0; i < nodes.getLength(); i++) {
            if (nodes.item(i) instanceof Element element) {
                list.add(element);
            }
        }
        return list;
    }

    private static List<Element> elementsByTag(Document document, String tag) {
        return elements(document).stream()
                .filter(element -> tag.equals(localName(element)))
                .toList();
    }

    private static List<Element> children(Element element) {
        List<Element> list = new ArrayList<>();
        NodeList nodes = element.getChildNodes();
        for (int i = 0; i < nodes.getLength(); i++) {
            if (nodes.item(i) instanceof Element child) {
                list.add(child);
            }
        }
        return list;
    }

    /** 忽略命名空间前缀取标签名（bpmn:sequenceFlow / bpmndi:BPMNEdge 等） */
    private static String localName(Element element) {
        String local = element.getLocalName();
        if (local != null) {
            return local;
        }
        String name = element.getTagName();
        int index = name.indexOf(':');
        return index >= 0 ? name.substring(index + 1) : name;
    }

    /**
     * 清洗结果
     *
     * @param xml            清洗后的 XML
     * @param changed        是否发生变更
     * @param removedFlowIds 被移除的连线ID
     */
    public record SanitizeResult(String xml, boolean changed, List<String> removedFlowIds) {
    }
}
