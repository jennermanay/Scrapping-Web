package pe.edu.monitoreo;

import java.awt.Color;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.apache.pdfbox.pdmodel.*;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.*;

final class PdfReport implements AutoCloseable {
    private static final Color RED = new Color(148, 23, 51);
    private static final Color INK = new Color(39, 34, 37);
    private static final Color MUTED = new Color(91, 78, 85);
    private static final Color TINT = new Color(249, 233, 236);
    private static final Color STRIPE = new Color(248, 246, 244);
    private static final float LEFT = 36, BOTTOM = 49, LABEL = 151, LINE = 13;
    private static final float WIDTH = PDRectangle.A4.getWidth() - 2 * LEFT;
    private final PDFont regular = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
    private final PDFont bold = new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);
    private final PDDocument document;
    private final ReportData report;
    private final String generated = Reports.generatedAt();
    private PDPageContentStream stream;
    private float cursor;

    private PdfReport(PDDocument document, ReportData report) {
        this.document = document;
        this.report = report;
    }

    static void write(ReportData data, Path path) throws IOException {
        try (var document = new PDDocument()) {
            document.getDocumentInformation().setTitle(data.title());
            try (var pdf = new PdfReport(document, data)) {
                pdf.render();
            }
            document.save(path.toFile());
        }
    }

    private void render() throws IOException {
        newPage();
        var headings = Reports.headings(report);
        if (report.rows().isEmpty()) {
            text("Sin registros para los filtros aplicados.", LEFT, cursor - 18, 11, regular, MUTED);
        }
        for (int index = 0; index < report.rows().size(); index++) {
            var row = report.rows().get(index);
            if (cursor - BOTTOM < 85) newPage();
            recordHeading(index + 1, false);
            for (int column = 0; column < headings.size(); column++) {
                field(index + 1, headings.get(column), row.get(column), column % 2 == 0);
            }
            cursor -= 12;
        }
    }

    private void newPage() throws IOException {
        close();
        var page = new PDPage(PDRectangle.A4);
        document.addPage(page);
        stream = new PDPageContentStream(document, page);
        float top = page.getMediaBox().getHeight() - 35;
        rectangle(LEFT, top, WIDTH, 4, RED);
        text("PLAZA VEA  /  MONITOREO DE PRECIOS", LEFT, top - 17, 9, bold, RED);
        cursor = top - 43;
        for (String line : wrap(report.title(), bold, 20, WIDTH)) {
            text(line, LEFT, cursor, 20, bold, INK);
            cursor -= 23;
        }
        text("Generado " + generated + "   |   " + report.rows().size() + " registros", LEFT, cursor, 10, regular, MUTED);
        cursor -= 17;
        rectangle(LEFT, 40, WIDTH, 1, TINT);
        text("Historial y reportes", LEFT, 25, 9, regular, MUTED);
        text("Página " + document.getNumberOfPages(), LEFT + WIDTH - 70, 25, 9, regular, MUTED);
    }

    private void recordHeading(int number, boolean continued) throws IOException {
        rectangle(LEFT, cursor - 25, WIDTH, 25, TINT);
        text("Registro " + number + (continued ? " · continuación" : ""), LEFT + 9, cursor - 16, 11, bold, RED);
        cursor -= 25;
    }

    private void field(int record, String heading, String value, boolean striped) throws IOException {
        var labels = wrap(heading, bold, 9, LABEL - 18);
        var values = wrap(value.isBlank() ? "—" : value, regular, 10, WIDTH - LABEL - 15);
        int lines = Math.max(labels.size(), values.size());
        for (int offset = 0; offset < lines;) {
            int available = (int) ((cursor - BOTTOM - 8) / LINE);
            if (available < 1 || (offset == 0 && lines > available && available < 3)) {
                newPage();
                recordHeading(record, true);
                available = (int) ((cursor - BOTTOM - 8) / LINE);
            }
            int count = Math.min(lines - offset, available);
            float height = 8 + count * LINE;
            if (striped) rectangle(LEFT, cursor - height, WIDTH, height, STRIPE);
            for (int line = 0; line < count; line++) {
                int index = offset + line;
                float y = cursor - 12 - line * LINE;
                if (index < labels.size()) text(labels.get(index), LEFT + 9, y, 9, bold, MUTED);
                if (index < values.size()) text(values.get(index), LEFT + LABEL, y, 10, regular, INK);
            }
            cursor -= height;
            offset += count;
        }
    }

    private void rectangle(float x, float y, float width, float height, Color color) throws IOException {
        stream.setNonStrokingColor(color);
        stream.addRect(x, y, width, height);
        stream.fill();
    }

    private void text(String text, float x, float y, float size, PDFont font, Color color) throws IOException {
        stream.beginText();
        stream.setNonStrokingColor(color);
        stream.setFont(font, size);
        stream.newLineAtOffset(x, y);
        stream.showText(text);
        stream.endText();
    }

    private static List<String> wrap(String source, PDFont font, float size, float width) throws IOException {
        var result = new ArrayList<String>();
        for (String paragraph : source.split("\\R", -1)) {
            var line = new StringBuilder();
            float used = 0;
            for (int codePoint : paragraph.codePoints().toArray()) {
                String character = new String(Character.toChars(codePoint == '\t' ? ' ' : codePoint));
                float advance;
                try {
                    advance = font.getStringWidth(character) * size / 1000;
                } catch (IllegalArgumentException unsupported) {
                    character = "?";
                    advance = font.getStringWidth(character) * size / 1000;
                }
                if (used + advance > width && !line.isEmpty()) {
                    int breakAt = line.lastIndexOf(" ");
                    if (breakAt > line.length() / 2) {
                        result.add(line.substring(0, breakAt));
                        line.delete(0, breakAt + 1);
                        used = font.getStringWidth(line.toString()) * size / 1000;
                    } else {
                        result.add(line.toString());
                        line.setLength(0);
                        used = 0;
                    }
                }
                line.append(character);
                used += advance;
            }
            result.add(line.toString());
        }
        return result;
    }

    @Override
    public void close() throws IOException {
        if (stream != null) {
            stream.close();
            stream = null;
        }
    }
}
