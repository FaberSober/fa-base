package com.faber.api.base.admin.service;

import com.faber.core.exception.BuzzException;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;
import static org.junit.jupiter.api.Assertions.*;

class GotenbergClientTest {
    @Test void conversionContract() throws Exception {
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        var body = new AtomicReference<String>();
        server.createContext("/forms/libreoffice/convert", exchange -> {
            body.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.ISO_8859_1));
            byte[] pdf = "%PDF-example".getBytes(StandardCharsets.US_ASCII);
            exchange.sendResponseHeaders(200, pdf.length);
            exchange.getResponseBody().write(pdf);
            exchange.close();
        });
        server.start();
        try {
            var url = "http://127.0.0.1:" + server.getAddress().getPort();
            byte[] input = {1,2,3};
            var client = new GotenbergClient(url);
            assertEquals(12, client.convert(input, "docx", 50, "").length);
            assertTrue(body.get().contains("name=\"files\""));
            assertTrue(body.get().contains("document.docx"));
            assertThrows(BuzzException.class, () -> client.convert(input, "doc", 8, null));
            assertThrows(BuzzException.class, () -> client.convert(input, "doc", 50, url + "/missing"));
            assertThrows(BuzzException.class, () -> client.convert(input, "exe", 50, null));
            assertThrows(BuzzException.class, () -> new GotenbergClient("").convert(input,"doc",50,null));
        } finally {
            server.stop(0);
        }
    }
}
