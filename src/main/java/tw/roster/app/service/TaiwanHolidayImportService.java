package tw.roster.app.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;

@Service
public class TaiwanHolidayImportService {
    private static final DateTimeFormatter COMPACT_DATE = DateTimeFormatter.ofPattern("yyyyMMdd");
    private final SpecialDateService specialDateService;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;

    public TaiwanHolidayImportService(SpecialDateService specialDateService, ObjectMapper objectMapper) {
        this.specialDateService = specialDateService;
        this.objectMapper = objectMapper;
        this.httpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    }

    public ImportResult importYear(int year) {
        if (year < 2020 || year > 2035) {
            throw new IllegalArgumentException("匯入年份請介於 2020 至 2035 年之間");
        }
        String url = "https://cdn.jsdelivr.net/gh/ruyut/TaiwanCalendar/data/" + year + ".json";
        try {
            HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                    .timeout(Duration.ofSeconds(15))
                    .GET()
                    .build();
            HttpResponse<String> res = httpClient.send(req, HttpResponse.BodyHandlers.ofString());
            if (res.statusCode() != 200) {
                throw new IllegalArgumentException("無法取得 " + year + " 年台灣行事曆資料（HTTP " + res.statusCode() + "），可能該年度尚未公布");
            }
            return importFromJson(year, res.body());
        } catch (IllegalArgumentException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new IllegalArgumentException("連線取得台灣國定假日資料失敗，請確認伺服器對外網路連線");
        }
    }

    public ImportResult importFromJson(int year, String json) {
        try {
            JsonNode root = objectMapper.readTree(json);
            if (!root.isArray()) {
                throw new IllegalArgumentException("台灣行事曆資料格式不正確");
            }
            int holidays = 0;
            int makeupWorkdays = 0;
            for (JsonNode node : root) {
                String dateStr = node.path("date").asText("");
                if (dateStr.length() != 8) continue;
                LocalDate date = LocalDate.parse(dateStr, COMPACT_DATE);
                if (date.getYear() != year) continue;
                boolean isHoliday = node.path("isHoliday").asBoolean(false);
                String desc = node.path("description").asText("").trim();
                boolean isWeekend = date.getDayOfWeek() == DayOfWeek.SATURDAY
                        || date.getDayOfWeek() == DayOfWeek.SUNDAY;

                if (isHoliday && !isWeekend) {
                    String label = desc.isEmpty() ? "國定假日" : desc;
                    specialDateService.upsert(null, true, date, "HOLIDAY", label, true);
                    holidays++;
                } else if (!isHoliday && isWeekend) {
                    String label = desc.isEmpty() ? "補行上班日" : desc;
                    specialDateService.upsert(null, true, date, "WEEKDAY", label, true);
                    makeupWorkdays++;
                }
            }
            return new ImportResult(year, holidays + makeupWorkdays, holidays, makeupWorkdays);
        } catch (IllegalArgumentException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new IllegalArgumentException("解析台灣國定假日資料失敗：" + ex.getMessage());
        }
    }

    public record ImportResult(int year, int totalImported, int holidays, int makeupWorkdays) { }
}
