package kr.jipsaja.collector;

import java.io.IOException;
import java.io.StringReader;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;

/** 국토교통부 아파트 매매 실거래가(RTMSDataSvcAptTrade) 응답 해석. */
final class TradeXml {
    record Page(List<Trade> trades, int totalCount) {}

    private TradeXml() {}

    static Page parse(String xml) throws IOException {
        Element root = document(xml).getDocumentElement();
        String code = text(root, "resultCode");
        if (!code.matches("0+")) {
            // 인증키 오류 등은 returnReasonCode가 담긴 다른 형식으로 온다
            throw new IOException("API 오류: " + String.join(" ", code, text(root, "resultMsg"),
                    text(root, "returnReasonCode"), text(root, "returnAuthMsg")).strip());
        }
        List<Trade> trades = new ArrayList<>();
        var items = root.getElementsByTagName("item");
        for (int i = 0; i < items.getLength(); i++) {
            Element item = (Element) items.item(i);
            boolean cancelled = !text(item, "cdealType").isEmpty() || !text(item, "cdealDay").isEmpty();
            boolean direct = text(item, "dealingGbn").equals("직거래");
            if (cancelled || direct) continue;
            trades.add(new Trade(text(item, "umdNm"), text(item, "jibun"), text(item, "aptNm"),
                    Double.parseDouble(text(item, "excluUseAr")), number(item, "buildYear"), number(item, "floor"),
                    LocalDate.of(number(item, "dealYear"), number(item, "dealMonth"), number(item, "dealDay")),
                    Long.parseLong(text(item, "dealAmount").replace(",", ""))));
        }
        return new Page(trades, number(root, "totalCount"));
    }

    private static Document document(String xml) throws IOException {
        try {
            var factory = DocumentBuilderFactory.newInstance();
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            var builder = factory.newDocumentBuilder();
            builder.setErrorHandler(null);
            return builder.parse(new InputSource(new StringReader(xml)));
        } catch (ParserConfigurationException | SAXException e) {
            throw new IOException("XML이 아닌 응답입니다", e);
        }
    }

    private static String text(Element parent, String tag) {
        var nodes = parent.getElementsByTagName(tag);
        return nodes.getLength() == 0 ? "" : nodes.item(0).getTextContent().strip();
    }

    private static int number(Element parent, String tag) {
        String value = text(parent, tag);
        return value.isEmpty() ? 0 : Integer.parseInt(value);
    }
}
