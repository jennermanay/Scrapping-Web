package pe.edu.monitoreo;

import java.io.IOException;
import java.nio.file.Path;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

final class ReportMailDraft {
    private static final String MAIL_COMPOSE = """
        on run argv
            set attachmentFile to POSIX file (item 1 of argv) as alias
            set messageSubject to item 2 of argv
            tell application "Mail"
                set draftMessage to make new outgoing message with properties {subject:messageSubject, content:"Hola," & return & return & "Adjunto el reporte seleccionado." & return & return, visible:false}
                tell content of draftMessage
                    make new attachment with properties {file name:attachmentFile} at after the last paragraph
                end tell
                set visible of draftMessage to true
                activate
            end tell
        end run
        """;

    private static final String OUTLOOK_COMPOSE = """
        $ErrorActionPreference = 'Stop'
        $outlook = New-Object -ComObject Outlook.Application
        $draft = $outlook.CreateItem(0)
        $draft.Subject = $env:MONITOREO_DRAFT_SUBJECT
        $draft.Body = "Hola,`r`n`r`nAdjunto el reporte seleccionado."
        [void] $draft.Attachments.Add($env:MONITOREO_DRAFT_ATTACHMENT)
        $draft.Display($false)
        """;

    private ReportMailDraft() {}

    static boolean open(Path attachment, String subject) throws IOException, InterruptedException {
        String os = System.getProperty("os.name").toLowerCase(Locale.ROOT);
        String path = attachment.toAbsolutePath().toString();
        ProcessBuilder builder;
        if (os.startsWith("windows")) {
            var windows = System.getenv("SystemRoot");
            if (windows == null) return false;
            var powershell = Path.of(windows, "System32", "WindowsPowerShell", "v1.0", "powershell.exe");
            String command = Base64.getEncoder().encodeToString(OUTLOOK_COMPOSE.getBytes(StandardCharsets.UTF_16LE));
            builder = new ProcessBuilder(powershell.toString(), "-NoProfile", "-NonInteractive", "-STA",
                "-EncodedCommand", command);
            builder.environment().put("MONITOREO_DRAFT_ATTACHMENT", path);
            builder.environment().put("MONITOREO_DRAFT_SUBJECT", subject);
        } else if (os.startsWith("mac")) {
            builder = new ProcessBuilder("/usr/bin/osascript", "-e", MAIL_COMPOSE, path, subject);
        } else {
            return false;
        }
        var process = builder.redirectOutput(ProcessBuilder.Redirect.DISCARD)
            .redirectError(ProcessBuilder.Redirect.DISCARD).start();
        try {
            return process.waitFor(90, TimeUnit.SECONDS) && process.exitValue() == 0;
        } finally {
            if (process.isAlive()) process.destroyForcibly();
        }
    }
}
