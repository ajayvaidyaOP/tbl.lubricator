package com.tbl.lubricator.service;

import com.tbl.lubricator.domain.Setting;
import com.tbl.lubricator.repo.SettingRepo;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.LinkedHashMap;
import java.util.Map;

/** Thresholds and options an Admin can change in Settings. Every key has a default; only known keys can be saved. */
@Service
public class SettingsService {
    private static final Map<String, String> DEFAULTS = new LinkedHashMap<>();

    static {
        String[][] d = {
                {"org.name", "TBL Systems (OPC) Private Limited"},
                {"grease.warn", "20"}, {"grease.crit", "15"}, {"grease.tankKg", "50"}, {"grease.densityKgPerL", "0.9"},
                // LiFePO4 12.8 V pack: replace from the battery datasheet and pilot tests
                {"battery.warnV", "12.8"}, {"battery.critV", "12.0"}, {"battery.warnPct", "20"}, {"charging.detectV", "13.7"},
                {"solar.warnA", "2.0"}, {"solar.critA", "1.0"}, {"solar.fromHour", "10"}, {"solar.toHour", "15"},
                {"temp.warnC", "55"}, {"temp.critC", "60"},
                {"comm.warnMin", "10"}, {"comm.critMin", "30"},
                {"pump.warnMissed", "1"}, {"pump.critMissed", "2"}, {"pump.wheelsPerDose", "300"},
                {"door.openMin", "1"},
                {"service.intervalDays", "90"},
                {"cof.compliantMax", "0.25"}, {"cof.marginalMax", "0.30"}, {"cof.intervalDays", "30"}, {"cof.dueSoonDays", "14"}, {"cof.minPhotos", "2"},
                {"uptime.targetPct", "95"},
                {"notify.app.enabled", "true"}, {"notify.email.enabled", "false"}, {"notify.whatsapp.enabled", "false"}, {"notify.sms.enabled", "false"},
        };
        for (String[] kv : d) DEFAULTS.put(kv[0], kv[1]);
    }

    private final SettingRepo repo;
    private volatile Map<String, String> cache;

    public SettingsService(SettingRepo repo) {
        this.repo = repo;
    }

    public Map<String, String> all() {
        Map<String, String> c = cache;
        if (c != null) return c;
        synchronized (this) {
            Map<String, String> m = new LinkedHashMap<>(DEFAULTS);
            for (Setting s : repo.findAll()) if (DEFAULTS.containsKey(s.settingKey)) m.put(s.settingKey, s.settingValue);
            cache = m;
            return m;
        }
    }

    public String get(String key) { return all().getOrDefault(key, DEFAULTS.get(key)); }
    public double dbl(String key) { return Double.parseDouble(get(key)); }
    public int intv(String key) { return (int) Math.round(dbl(key)); }
    public boolean bool(String key) { return Boolean.parseBoolean(get(key)); }

    public synchronized void putAll(Map<String, String> in) {
        for (Map.Entry<String, String> e : in.entrySet()) {
            String key = e.getKey();
            String val = e.getValue() == null ? "" : e.getValue().trim();
            String def = DEFAULTS.get(key);
            if (def == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown setting " + key);
            if (val.length() > 100) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Value too long for " + key);
            if (def.matches("-?\\d+(\\.\\d+)?")) {
                try {
                    double v = Double.parseDouble(val);
                    if (v < -1_000_000 || v > 1_000_000) throw new NumberFormatException();
                } catch (NumberFormatException ex) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, key + " must be a number");
                }
            } else if (def.equals("true") || def.equals("false")) {
                if (!val.equals("true") && !val.equals("false")) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, key + " must be true or false");
            }
        }
        for (Map.Entry<String, String> e : in.entrySet()) {
            Setting s = new Setting();
            s.settingKey = e.getKey();
            s.settingValue = e.getValue().trim();
            repo.save(s);
        }
        cache = null;
    }
}
