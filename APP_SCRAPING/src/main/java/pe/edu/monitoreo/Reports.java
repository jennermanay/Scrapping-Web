package pe.edu.monitoreo;

import java.io.IOException;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;
import org.apache.commons.csv.*;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

public final class Reports {
    private static final Pattern FORMULA = Pattern.compile("^[\\s]*[=+@-]", Pattern.UNICODE_CHARACTER_CLASS);
    private static final Pattern NEGATIVE_NUMBER = Pattern.compile("-[0-9]+(?:[.,][0-9]+)?");
    private static final Map<String, String> HEADINGS = Map.ofEntries(
        Map.entry("propio", "Precio Plaza Vea"), Map.entry("externo", "Precio competencia"),
        Map.entry("propio_capturado", "Precio Plaza Vea capturado"), Map.entry("costo", "Costo unitario"),
        Map.entry("capturado_en", "Fecha de captura"), Map.entry("validado_en", "Fecha de validación"),
        Map.entry("atendida_en", "Fecha de atención"), Map.entry("registrado_por", "Registrado por"),
        Map.entry("variacion", "Variación"), Map.entry("condicion", "Condición"),
        Map.entry("homologacion", "Homologación"), Map.entry("ejecucion", "Ejecución"),
        Map.entry("parametros", "Parámetros"), Map.entry("precio_anterior", "Precio anterior"),
        Map.entry("resumen_busqueda", "Resumen de búsqueda"), Map.entry("titulo", "Título")
    );

    private Reports() {}

    static List<String> headings(ReportData report) {
        return report.columns().stream().map(column -> {
            String key = column.toLowerCase(Locale.ROOT);
            if (key.equals("url")) return "URL";
            String words = column.replace('_', ' ');
            return HEADINGS.getOrDefault(key, words.isEmpty() ? words :
                words.substring(0, 1).toUpperCase(Locale.ROOT) + words.substring(1));
        }).toList();
    }

    static String generatedAt() {
        return ZonedDateTime.now(ZoneId.of("America/Lima"))
            .format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm '· Lima'"));
    }

    public static void csv(ReportData report, Path path) throws IOException {
        try (var writer = Files.newBufferedWriter(path, StandardCharsets.UTF_8)) {
            writer.write('\ufeff');
            writer.write(csvLine(headings(report)));
            writer.write("\r\n");
            for (var row : report.rows()) {
                writer.write(csvLine(row));
                writer.write("\r\n");
            }
        }
    }

    static String csvLine(List<String> values) {
        var buffer = new StringWriter();
        var format = CSVFormat.DEFAULT.builder().setQuoteMode(QuoteMode.ALL).setRecordSeparator("").get();
        try (var printer = new CSVPrinter(buffer, format)) {
            printer.printRecord(values.stream().map(Reports::safeCsv).toList());
        } catch (IOException error) {
            throw new java.io.UncheckedIOException(error);
        }
        return buffer.toString();
    }

    private static String safeCsv(String value) {
        boolean leadingControl = !value.isEmpty() && "\t\r\n".indexOf(value.charAt(0)) >= 0;
        boolean formula = FORMULA.matcher(value).find() && !NEGATIVE_NUMBER.matcher(value).matches();
        return leadingControl || formula ? "'" + value : value;
    }

    public static void xlsx(ReportData report, Path path) throws IOException {
        final int headerIndex = 3;
        if (report.columns().size() > 16384 || report.rows().size() > 1048575 - headerIndex) {
            throw new IllegalArgumentException("El reporte excede la capacidad de una hoja Excel.");
        }
        var headings = headings(report);
        try (var workbook = new XSSFWorkbook()) {
            var sheet = workbook.createSheet("Reporte");
            var titleStyle = style(workbook, IndexedColors.DARK_RED, IndexedColors.WHITE, 16, true);
            var metadata = style(workbook, IndexedColors.ROSE, IndexedColors.BLACK, 11, false);
            var header = style(workbook, IndexedColors.DARK_RED, IndexedColors.WHITE, 11, true);
            var body = style(workbook, IndexedColors.WHITE, IndexedColors.BLACK, 11, false);
            var alternate = style(workbook, IndexedColors.GREY_25_PERCENT, IndexedColors.BLACK, 11, false);
            int last = headings.size() - 1;
            int bannerLast = Math.min(4, last);
            banner(sheet, 0, bannerLast, report.title(), titleStyle, 30);
            banner(sheet, 1, bannerLast, "Generado " + generatedAt() + "   |   " + report.rows().size() + " registros", metadata, 28);
            var headers = sheet.createRow(headerIndex);
            headers.setHeightInPoints(30);
            int[] widths = new int[headings.size()];
            for (int column = 0; column < headings.size(); column++) {
                String heading = headings.get(column);
                int width = Math.max(heading.length() + 4, 16);
                for (var row : report.rows()) width = Math.max(width, Math.min(48, row.get(column).length() + 3));
                widths[column] = Math.min(48, width);
                sheet.setColumnWidth(column, widths[column] * 256);
                cell(headers, column, heading, header);
            }
            if (last == 0) sheet.setColumnWidth(0, Math.max(widths[0], 42) * 256);
            for (int index = 0; index < report.rows().size(); index++) {
                var row = sheet.createRow(headerIndex + 1 + index);
                var values = report.rows().get(index);
                int lines = 1;
                for (int column = 0; column <= last; column++) {
                    String value = values.get(column);
                    if (value.length() > 32767) throw new IllegalArgumentException("Una celda excede el límite de texto Excel.");
                    cell(row, column, value, index % 2 == 0 ? body : alternate);
                    int width = Math.max(1, widths[column] - 4);
                    int estimate = 0;
                    for (String line : value.split("\\R", -1)) estimate += Math.max(1, (line.length() + width - 1) / width);
                    lines = Math.max(lines, estimate);
                }
                row.setHeightInPoints(Math.min(390, 8 + 15 * lines));
            }
            sheet.createFreezePane(0, headerIndex + 1);
            if (last >= 0) sheet.setAutoFilter(new CellRangeAddress(headerIndex, headerIndex + report.rows().size(), 0, last));
            else banner(sheet, headerIndex + 1, -1, "Sin columnas para mostrar", body, 22);
            if (last >= 0 && report.rows().isEmpty()) banner(sheet, headerIndex + 1, bannerLast, "Sin registros para los filtros aplicados", body, 26);
            workbook.getProperties().getCoreProperties().setTitle(report.title());
            try (var output = Files.newOutputStream(path)) {
                workbook.write(output);
            }
        }
    }

    private static void banner(Sheet sheet, int index, int last, String text, CellStyle style, float height) {
        var row = sheet.createRow(index);
        row.setHeightInPoints(height);
        cell(row, 0, text, style);
        for (int column = 1; column <= last; column++) cell(row, column, "", style);
        if (last > 0) sheet.addMergedRegion(new CellRangeAddress(index, index, 0, last));
    }

    private static void cell(Row row, int column, String text, CellStyle style) {
        var cell = row.createCell(column, CellType.STRING);
        cell.setCellValue(text);
        cell.setCellStyle(style);
    }

    private static CellStyle style(Workbook workbook, IndexedColors fill, IndexedColors ink, int size, boolean bold) {
        var font = workbook.createFont();
        font.setFontName("Calibri");
        font.setFontHeightInPoints((short) size);
        font.setColor(ink.getIndex());
        font.setBold(bold);
        var style = workbook.createCellStyle();
        style.setFont(font);
        style.setFillForegroundColor(fill.getIndex());
        style.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        style.setVerticalAlignment(VerticalAlignment.CENTER);
        style.setWrapText(true);
        return style;
    }

    public static void pdf(ReportData report, Path path) throws IOException {
        PdfReport.write(report, path);
    }
}
