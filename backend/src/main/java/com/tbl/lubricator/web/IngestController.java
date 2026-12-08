package com.tbl.lubricator.web;

import com.tbl.lubricator.config.Hashing;
import com.tbl.lubricator.domain.Machine;
import com.tbl.lubricator.repo.MachineRepo;
import com.tbl.lubricator.service.IngestService;
import com.tbl.lubricator.service.SmsParser;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Machine data endpoint (RUT200 "Data to Server" or a gateway). Every machine has its own secret key in the X-Device-Key header,
 * so a key taken from one machine cannot send data for another. Unknown machine and wrong key give the same answer.
 */
@RestController
@RequestMapping("/api/ingest")
public class IngestController {
    private static final Logger log = LoggerFactory.getLogger(IngestController.class);
    private final IngestService ingest;
    private final MachineRepo machines;
    private final SmsParser sms;

    public IngestController(IngestService ingest, MachineRepo machines, SmsParser sms) {
        this.ingest = ingest;
        this.machines = machines;
        this.sms = sms;
    }

    @PostMapping("/readings")
    public Map<String, String> readings(@RequestHeader(value = "X-Device-Key", required = false) String key,
                                        @Valid @RequestBody Dto.ReadingIn in, HttpServletRequest req) {
        Machine m = machines.findByMachineCode(in.machineCode().trim()).orElse(null);
        boolean ok = m != null && m.deviceKeyHash != null && key != null && key.length() <= 200
                && MessageDigest.isEqual(Hashing.sha256Hex(key).getBytes(StandardCharsets.UTF_8),
                                         m.deviceKeyHash.getBytes(StandardCharsets.UTF_8));
        if (!ok) {
            log.warn("Rejected machine message for '{}' from {}", in.machineCode().replaceAll("[\\r\\n]", ""), req.getRemoteAddr());
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid device credentials");
        }
        return Map.of("status", ingest.ingest(in).status.name());
    }

    /**
     * Genie Pro SMS forwarded by the router (RUT200 SMS forwarding to HTTP) or by an SMS gateway. Send the message text as the body
     * (plain text, or JSON with a "text" or "message" field), the machine key in X-Device-Key and the machine as ?machine=TBL-001 on
     * the URL (the device messages do not name the machine, so each router posts to its own URL).
     */
    @PostMapping(value = "/sms", consumes = {"text/plain", "application/json", "application/x-www-form-urlencoded"})
    public Map<String, String> sms(@RequestHeader(value = "X-Device-Key", required = false) String key,
                                   @RequestParam(value = "machine", required = false) String machine,
                                   @RequestParam(value = "text", required = false) String textParam,
                                   @RequestBody(required = false) String body, HttpServletRequest req) {
        String text = textParam != null ? textParam : body;
        if (text != null && text.trim().startsWith("{")) {
            Matcher jm = Pattern.compile("\"(?:text|message|msg|body)\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"").matcher(text);
            if (jm.find()) text = jm.group(1).replace("\\n", "\n").replace("\\\"", "\"");
        }
        if (text != null && text.length() > 1000) text = text.substring(0, 1000);
        Machine m = machine == null ? null : machines.findByMachineCode(machine.trim()).orElse(null);
        boolean ok = m != null && m.deviceKeyHash != null && key != null && key.length() <= 200
                && MessageDigest.isEqual(Hashing.sha256Hex(key).getBytes(StandardCharsets.UTF_8),
                                         m.deviceKeyHash.getBytes(StandardCharsets.UTF_8));
        if (!ok) {
            log.warn("Rejected machine SMS from {}", req.getRemoteAddr());
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid device credentials");
        }
        java.util.List<SmsParser.Event> events = sms.parse(text);
        if (events.isEmpty()) {
            log.warn("Unrecognised machine SMS for {}", m.machineCode);
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "Message not recognised");
        }
        return Map.of("status", ingest.ingestEvents(m.machineCode, events).status.name());
    }
}
