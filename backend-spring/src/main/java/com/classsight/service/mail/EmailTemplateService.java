package com.classsight.service.mail;

import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Renders transactional email templates from classpath resources:
 * templates/mail/&lt;template&gt;.subject, &lt;template&gt;.txt and &lt;template&gt;.html.
 * Variables use {{name}} placeholders replaced from a string map; missing keys
 * render as empty strings. Templates never receive raw tokens — the caller passes
 * only the already-rendered actionUrl.
 */
@Service
public class EmailTemplateService {

    private static final String TEMPLATE_DIR = "templates/mail/";
    private static final Pattern VAR_PATTERN = Pattern.compile("\\{\\{\\s*([A-Za-z0-9_]+)\\s*}}");

    public record RenderedEmail(String subject, String textBody, String htmlBody) {}

    public RenderedEmail render(String template, Map<String, String> variables) {
        Map<String, String> vars = variables == null ? Map.of() : variables;
        String subject = substitute(load(TEMPLATE_DIR + template + ".subject"), vars).trim();
        String text = substitute(load(TEMPLATE_DIR + template + ".txt"), vars);
        String html = substitute(load(TEMPLATE_DIR + template + ".html"), vars);
        return new RenderedEmail(subject, text, html);
    }

    private String load(String path) {
        ClassPathResource resource = new ClassPathResource(path);
        try (InputStream in = resource.getInputStream()) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException("Missing mail template resource: " + path, e);
        }
    }

    private String substitute(String template, Map<String, String> vars) {
        if (template == null || template.isEmpty()) {
            return "";
        }
        Matcher matcher = VAR_PATTERN.matcher(template);
        StringBuilder out = new StringBuilder(template.length());
        Map<String, String> lookup = new LinkedHashMap<>(vars);
        while (matcher.find()) {
            String key = matcher.group(1);
            String replacement = lookup.getOrDefault(key, "");
            matcher.appendReplacement(out, Matcher.quoteReplacement(replacement));
        }
        matcher.appendTail(out);
        return out.toString();
    }
}
