package com.faber.api.base.rbac.biz;

import com.faber.api.base.rbac.enums.RbacMenuScopeEnum;
import com.faber.core.exception.BuzzException;
import org.w3c.dom.Attr;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NamedNodeMap;
import org.w3c.dom.NodeList;
import org.w3c.dom.traversal.DocumentTraversal;
import org.w3c.dom.traversal.NodeFilter;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;
import org.xml.sax.helpers.DefaultHandler;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import java.io.IOException;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.util.Set;
import java.util.regex.Pattern;

final class RbacMenuSvg {
    private static final int MAX_BYTES = 16 * 1024;
    private static final String SVG_NS = "http://www.w3.org/2000/svg";
    private static final String XLINK_NS = "http://www.w3.org/1999/xlink";
    private static final Set<String> ELEMENTS = Set.of(
            "svg", "g", "defs", "path", "rect", "circle", "ellipse", "line", "polyline", "polygon",
            "linearGradient", "radialGradient", "stop", "clipPath", "mask", "title", "desc");
    private static final Set<String> GEOMETRY = Set.of(
            "id", "width", "height", "viewBox", "preserveAspectRatio", "version", "transform", "d", "points",
            "x", "y", "x1", "x2", "y1", "y2", "cx", "cy", "r", "rx", "ry", "fx", "fy", "fr",
            "gradientUnits", "gradientTransform", "spreadMethod", "offset", "clipPathUnits", "maskUnits", "maskContentUnits");
    private static final Set<String> PAINT = Set.of("fill", "stroke", "color", "stop-color");
    private static final Set<String> PRESENTATION = Set.of(
            "opacity", "fill-opacity", "fill-rule", "stroke-opacity", "stroke-width", "stroke-linecap",
            "stroke-linejoin", "stroke-miterlimit", "stroke-dasharray", "stroke-dashoffset", "clip-rule",
            "stop-opacity", "vector-effect", "display", "visibility", "mask-type");
    private static final Pattern FRAGMENT = Pattern.compile("#[A-Za-z0-9_.:-]+");
    private static final Pattern LOCAL_URL = Pattern.compile("url\\(\\s*#[A-Za-z0-9_.:-]+\\s*\\)");
    private static final Pattern COLOR = Pattern.compile(
            "#[0-9a-fA-F]{3,8}|[A-Za-z]+|(?:rgb|rgba|hsl|hsla)\\([-+0-9.eE%,/\\s]+\\)",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern SIMPLE_VALUE = Pattern.compile("[-+A-Za-z0-9.,%\\s]+");

    private RbacMenuSvg() {
    }

    static String validate(String svg, RbacMenuScopeEnum scope) {
        if (svg == null) {
            return "";
        }
        if (svg.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES) {
            throw new BuzzException("菜单 SVG 图标大小不能超过 16 KB");
        }
        if (svg.isBlank()) {
            return "";
        }
        if (scope != RbacMenuScopeEnum.WEB) {
            throw new BuzzException("自定义 SVG 图标仅支持网页端菜单");
        }

        String content = svg.stripLeading();
        if (content.startsWith("\uFEFF")) {
            content = content.substring(1).stripLeading();
        }
        Document document = parse(content);
        Element root = document.getDocumentElement();
        if (!"svg".equals(root.getLocalName())
                || ((DocumentTraversal) document).createNodeIterator(document,
                        NodeFilter.SHOW_PROCESSING_INSTRUCTION, null, false).nextNode() != null) {
            throw invalidSvg();
        }
        NodeList elements = document.getElementsByTagName("*");
        for (int i = 0; i < elements.getLength(); i++) {
            validateElement((Element) elements.item(i));
        }
        return content.replaceFirst("^<\\?xml\\s+[^?]*\\?>", "").strip();
    }

    private static Document parse(String content) {
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newDefaultInstance();
            factory.setNamespaceAware(true);
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
            factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
            factory.setAttribute("http://www.oracle.com/xml/jaxp/properties/maxElementDepth", 64);
            var builder = factory.newDocumentBuilder();
            builder.setErrorHandler(new DefaultHandler());
            return builder.parse(new InputSource(new StringReader(content)));
        } catch (ParserConfigurationException | SAXException | IOException exception) {
            throw invalidSvg();
        }
    }

    private static void validateElement(Element element) {
        if (!SVG_NS.equals(element.getNamespaceURI()) || !ELEMENTS.contains(element.getLocalName())) {
            throw invalidSvg();
        }
        NamedNodeMap attributes = element.getAttributes();
        for (int i = 0; i < attributes.getLength(); i++) {
            if (!isAllowed((Attr) attributes.item(i))) {
                throw invalidSvg();
            }
        }
    }

    private static boolean isAllowed(Attr attribute) {
        String namespace = attribute.getNamespaceURI();
        String name = attribute.getLocalName();
        String value = attribute.getValue().strip();
        if (XMLConstants.XMLNS_ATTRIBUTE_NS_URI.equals(namespace)) {
            return SVG_NS.equals(value) || XLINK_NS.equals(value);
        }
        if ("href".equals(name)) {
            return (namespace == null || XLINK_NS.equals(namespace)) && FRAGMENT.matcher(value).matches();
        }
        if (namespace != null) {
            return false;
        }
        if ("style".equals(name)) {
            for (String declaration : value.split(";")) {
                if (declaration.isBlank()) continue;
                String[] property = declaration.split(":", 2);
                if (property.length != 2 || !isPresentation(property[0].strip(), property[1].strip())) {
                    return false;
                }
            }
            return true;
        }
        return GEOMETRY.contains(name) || isPresentation(name, value);
    }

    private static boolean isPresentation(String name, String value) {
        if (PAINT.contains(name)) {
            return COLOR.matcher(value).matches() || LOCAL_URL.matcher(value).matches();
        }
        if ("clip-path".equals(name) || "mask".equals(name)) {
            return "none".equals(value) || LOCAL_URL.matcher(value).matches();
        }
        return PRESENTATION.contains(name) && SIMPLE_VALUE.matcher(value).matches();
    }

    private static BuzzException invalidSvg() {
        return new BuzzException("菜单 SVG 格式无效或包含不支持的内容，请使用不含脚本及外部资源的 SVG");
    }
}
