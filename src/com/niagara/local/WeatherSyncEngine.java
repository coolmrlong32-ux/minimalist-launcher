package com.niagara.local;

import android.Manifest;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.LocationManager;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

/**
 * 轻量级实时天气与城市预报同步引擎 (WeatherSyncEngine v2.11.0)：
 * - 支持系统定位自动获取，或通过 Open-Meteo Geocoding 免权限手动选城；
 * - 单次请求聚合拉取当前体感/湿度/风速 + 12 小时逐时预报 + 未来 5 天高低温与降水概率；
 * - 结果缓存至 SharedPreferences（自动 25 分钟节流刷新），启动首帧零等待、零卡顿。
 */
final class WeatherSyncEngine {

    interface Callback {
        void onWeatherUpdated(String summary);
    }

    interface CitySearchCallback {
        void onResults(List<CityCandidate> cities);
    }

    static final class CityCandidate {
        final String name;
        final String admin;
        final String country;
        final double lat;
        final double lon;

        CityCandidate(String name, String admin, String country, double lat, double lon) {
            this.name = name == null ? "" : name;
            this.admin = admin == null ? "" : admin;
            this.country = country == null ? "" : country;
            this.lat = lat;
            this.lon = lon;
        }
    }

    static final class HourlyPoint {
        final String timeLabel;
        final int tempC;
        final int wmoCode;
        final int precipProb;

        HourlyPoint(String timeLabel, int tempC, int wmoCode, int precipProb) {
            this.timeLabel = timeLabel;
            this.tempC = tempC;
            this.wmoCode = wmoCode;
            this.precipProb = precipProb;
        }
    }

    static final class DailyPoint {
        final String dateLabel;
        final String weekdayLabel;
        final int minTempC;
        final int maxTempC;
        final int wmoCode;
        final int precipProb;

        DailyPoint(String dateLabel, String weekdayLabel, int minTempC, int maxTempC, int wmoCode, int precipProb) {
            this.dateLabel = dateLabel;
            this.weekdayLabel = weekdayLabel;
            this.minTempC = minTempC;
            this.maxTempC = maxTempC;
            this.wmoCode = wmoCode;
            this.precipProb = precipProb;
        }
    }

    static final class ForecastSnapshot {
        final String cityName;
        final int currentTempC;
        final String currentCond;
        final int currentWmo;
        final int apparentTempC;
        final int humidity;
        final int windKmh;
        final String sunrise;
        final String sunset;
        final long updatedAtMs;
        final List<HourlyPoint> hourly;
        final List<DailyPoint> daily;

        ForecastSnapshot(String cityName, int currentTempC, String currentCond, int currentWmo,
                         int apparentTempC, int humidity, int windKmh,
                         String sunrise, String sunset, long updatedAtMs,
                         List<HourlyPoint> hourly, List<DailyPoint> daily) {
            this.cityName = cityName;
            this.currentTempC = currentTempC;
            this.currentCond = currentCond;
            this.currentWmo = currentWmo;
            this.apparentTempC = apparentTempC;
            this.humidity = humidity;
            this.windKmh = windKmh;
            this.sunrise = sunrise;
            this.sunset = sunset;
            this.updatedAtMs = updatedAtMs;
            this.hourly = hourly;
            this.daily = daily;
        }
    }

    private static final String PREF_FILE = "niagara_local";
    private static final String K_WEATHER_TEXT = "weather_cache_text_v1";
    private static final String K_WEATHER_TIME = "weather_cache_time_v1";
    static final String K_WEATHER_CITY_NAME = "weather_city_name_v1";
    static final String K_WEATHER_CITY_LAT = "weather_city_lat_v1";
    static final String K_WEATHER_CITY_LON = "weather_city_lon_v1";
    static final String K_WEATHER_FORECAST_JSON = "weather_forecast_json_v1";
    static final String K_WEATHER_FORECAST_TIME = "weather_forecast_time_v1";
    private static final long REFRESH_INTERVAL_MS = 25L * 60L * 1000L;
    private static final String K_SUNRISE_MIN = "sun_sunrise_min_v1";
    private static final String K_SUNSET_MIN = "sun_sunset_min_v1";
    private static final String K_SUN_DOY = "sun_day_of_year_v1";
    private static final long CACHE_VALID_MS = 6L * 60L * 60L * 1000L;

    static final int SOLAR_DAY = 0;
    static final int SOLAR_SUNRISE = 1;
    static final int SOLAR_SUNSET = 2;
    static final int SOLAR_NIGHT = 3;

    private static volatile boolean isFetching = false;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    static boolean hasLocationPermission(Context ctx) {
        if (ctx == null) return false;
        return ctx.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
                || ctx.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    static String getManualCityName(Context ctx) {
        if (ctx == null) return "";
        return ctx.getSharedPreferences(PREF_FILE, Context.MODE_PRIVATE)
                .getString(K_WEATHER_CITY_NAME, "").trim();
    }

    static boolean hasManualCity(Context ctx) {
        if (ctx == null) return false;
        SharedPreferences sp = ctx.getSharedPreferences(PREF_FILE, Context.MODE_PRIVATE);
        return !sp.getString(K_WEATHER_CITY_NAME, "").trim().isEmpty()
                && !sp.getString(K_WEATHER_CITY_LAT, "").isEmpty()
                && !sp.getString(K_WEATHER_CITY_LON, "").isEmpty();
    }

    static void setManualCity(Context ctx, String name, double lat, double lon) {
        if (ctx == null || name == null || name.trim().isEmpty()) return;
        ctx.getSharedPreferences(PREF_FILE, Context.MODE_PRIVATE)
                .edit()
                .putString(K_WEATHER_CITY_NAME, name.trim())
                .putString(K_WEATHER_CITY_LAT, Double.toString(lat))
                .putString(K_WEATHER_CITY_LON, Double.toString(lon))
                .putLong(K_WEATHER_TIME, 0L)
                .putLong(K_WEATHER_FORECAST_TIME, 0L)
                .apply();
    }

    static void clearManualCity(Context ctx) {
        if (ctx == null) return;
        ctx.getSharedPreferences(PREF_FILE, Context.MODE_PRIVATE)
                .edit()
                .remove(K_WEATHER_CITY_NAME)
                .remove(K_WEATHER_CITY_LAT)
                .remove(K_WEATHER_CITY_LON)
                .putLong(K_WEATHER_TIME, 0L)
                .putLong(K_WEATHER_FORECAST_TIME, 0L)
                .apply();
    }

    static void searchCitiesAsync(final String query, final CitySearchCallback cb) {
        final String clean = query == null ? "" : query.trim();
        if (clean.isEmpty() || cb == null) return;
        AppExecutors.execute(() -> {
            final List<CityCandidate> out = new ArrayList<>();
            try {
                String url = "https://geocoding-api.open-meteo.com/v1/search?name="
                        + URLEncoder.encode(clean, "UTF-8")
                        + "&count=6&language=zh&format=json";
                String body = httpGet(url, 6500);
                if (body != null && !body.isEmpty()) {
                    JSONObject root = new JSONObject(body);
                    JSONArray arr = root.optJSONArray("results");
                    if (arr != null) {
                        for (int i = 0; i < arr.length(); i++) {
                            JSONObject o = arr.optJSONObject(i);
                            if (o == null) continue;
                            String name = o.optString("name", "").trim();
                            if (name.isEmpty()) continue;
                            out.add(new CityCandidate(
                                    name,
                                    o.optString("admin1", ""),
                                    o.optString("country", ""),
                                    o.optDouble("latitude", 0.0),
                                    o.optDouble("longitude", 0.0)));
                        }
                    }
                }
            } catch (Throwable ignored) {}
            MAIN.post(() -> cb.onResults(out));
        });
    }

    static String getCachedSummary(Context ctx) {
        if (ctx == null) return "";
        SharedPreferences sp = ctx.getSharedPreferences(PREF_FILE, Context.MODE_PRIVATE);
        String text = sp.getString(K_WEATHER_TEXT, "");
        long ts = sp.getLong(K_WEATHER_TIME, 0L);
        if (text == null || text.isEmpty()) return "";
        if (System.currentTimeMillis() - ts > CACHE_VALID_MS) return "";
        if (containsAsciiLetters(text)) {
            int spIdx = text.indexOf(' ');
            if (spIdx > 0 && spIdx < text.length() - 1) {
                String head = text.substring(0, spIdx);
                String tail = text.substring(spIdx + 1).trim();
                text = head + " " + simplifyCondition(englishCondToChinese(tail));
            }
        }
        return text;
    }

    static ForecastSnapshot getCachedForecast(Context ctx) {
        if (ctx == null) return null;
        SharedPreferences sp = ctx.getSharedPreferences(PREF_FILE, Context.MODE_PRIVATE);
        String raw = sp.getString(K_WEATHER_FORECAST_JSON, "");
        long ts = sp.getLong(K_WEATHER_FORECAST_TIME, 0L);
        if (raw.isEmpty() || System.currentTimeMillis() - ts > CACHE_VALID_MS) return null;
        try {
            JSONObject obj = new JSONObject(raw);
            List<HourlyPoint> hourly = new ArrayList<>();
            JSONArray hArr = obj.optJSONArray("hourly");
            if (hArr != null) {
                for (int i = 0; i < hArr.length(); i++) {
                    JSONObject h = hArr.optJSONObject(i);
                    if (h != null) {
                        hourly.add(new HourlyPoint(
                                h.optString("t", ""),
                                h.optInt("c", 0),
                                h.optInt("w", 0),
                                h.optInt("p", 0)));
                    }
                }
            }
            List<DailyPoint> daily = new ArrayList<>();
            JSONArray dArr = obj.optJSONArray("daily");
            if (dArr != null) {
                for (int i = 0; i < dArr.length(); i++) {
                    JSONObject d = dArr.optJSONObject(i);
                    if (d != null) {
                        daily.add(new DailyPoint(
                                d.optString("d", ""),
                                d.optString("wd", ""),
                                d.optInt("min", 0),
                                d.optInt("max", 0),
                                d.optInt("w", 0),
                                d.optInt("p", 0)));
                    }
                }
            }
            return new ForecastSnapshot(
                    obj.optString("city", "当前位置"),
                    obj.optInt("temp", 0),
                    obj.optString("cond", ""),
                    obj.optInt("wmo", 0),
                    obj.optInt("feels", obj.optInt("temp", 0)),
                    obj.optInt("hum", 0),
                    obj.optInt("wind", 0),
                    obj.optString("sr", "--:--"),
                    obj.optString("ss", "--:--"),
                    ts,
                    hourly,
                    daily);
        } catch (Throwable ignored) {
            return null;
        }
    }

    static void fetchWeatherAsync(final Context ctx, final boolean force, final Callback cb) {
        if (ctx == null) return;
        final boolean manual = hasManualCity(ctx);
        if (!manual && !hasLocationPermission(ctx)) return;
        final Context appCtx = ctx.getApplicationContext();
        SharedPreferences sp = appCtx.getSharedPreferences(PREF_FILE, Context.MODE_PRIVATE);
        long lastTs = sp.getLong(K_WEATHER_TIME, 0L);
        String cached = sp.getString(K_WEATHER_TEXT, "");
        boolean missingForecast = sp.getString(K_WEATHER_FORECAST_JSON, "").isEmpty();
        if (!force && !missingForecast && cached != null && !cached.isEmpty()
                && (System.currentTimeMillis() - lastTs) < REFRESH_INTERVAL_MS) {
            return;
        }
        if (isFetching) return;
        isFetching = true;

        AppExecutors.execute(() -> {
            String result = "";
            try {
                if (manual) {
                    String mName = sp.getString(K_WEATHER_CITY_NAME, "当前城市");
                    double lat = Double.parseDouble(sp.getString(K_WEATHER_CITY_LAT, "0"));
                    double lon = Double.parseDouble(sp.getString(K_WEATHER_CITY_LON, "0"));
                    result = fetchFromOpenMeteo(appCtx, lat, lon, mName);
                } else {
                    Location loc = getBestLastKnownLocation(appCtx);
                    if (loc != null) {
                        result = fetchFromOpenMeteo(appCtx, loc.getLatitude(), loc.getLongitude(), "当前位置");
                    }
                    if (result.isEmpty()) {
                        result = fetchFromWttrFallback();
                    }
                }
                if (!result.isEmpty()) {
                    appCtx.getSharedPreferences(PREF_FILE, Context.MODE_PRIVATE)
                            .edit()
                            .putString(K_WEATHER_TEXT, result)
                            .putLong(K_WEATHER_TIME, System.currentTimeMillis())
                            .apply();
                }
            } catch (Throwable ignored) {
            } finally {
                isFetching = false;
            }
            if (!result.isEmpty() && cb != null) {
                final String finalRes = result;
                MAIN.post(() -> cb.onWeatherUpdated(finalRes));
            }
        });
    }

    private static Location getBestLastKnownLocation(Context ctx) {
        try {
            LocationManager lm = (LocationManager) ctx.getSystemService(Context.LOCATION_SERVICE);
            if (lm == null) return null;
            List<String> providers = lm.getProviders(true);
            Location best = null;
            if (providers != null) {
                for (String p : providers) {
                    try {
                        Location l = lm.getLastKnownLocation(p);
                        if (l == null) continue;
                        if (best == null || l.getTime() > best.getTime()) {
                            best = l;
                        }
                    } catch (SecurityException ignored) {}
                }
            }
            return best;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static String fetchFromOpenMeteo(Context ctx, double lat, double lon, String cityLabel) {
        try {
            String urlStr = String.format(Locale.US,
                    "https://api.open-meteo.com/v1/forecast?latitude=%.4f&longitude=%.4f"
                            + "&current_weather=true&current=apparent_temperature,relative_humidity_2m,wind_speed_10m"
                            + "&hourly=temperature_2m,weathercode,precipitation_probability"
                            + "&daily=weathercode,temperature_2m_max,temperature_2m_min,precipitation_probability_max,sunrise,sunset"
                            + "&forecast_days=5&timezone=auto",
                    lat, lon);
            String body = httpGet(urlStr, 7000);
            if (body == null || body.isEmpty()) return "";
            JSONObject root = new JSONObject(body);
            String srStr = "--:--", ssStr = "--:--";
            JSONObject daily = root.optJSONObject("daily");
            if (daily != null) {
                JSONArray srArr = daily.optJSONArray("sunrise");
                JSONArray ssArr = daily.optJSONArray("sunset");
                if (srArr != null && srArr.length() > 0 && ssArr != null && ssArr.length() > 0) {
                    int srMin = parseIsoTimeMinutes(srArr.optString(0, ""));
                    int ssMin = parseIsoTimeMinutes(ssArr.optString(0, ""));
                    if (srMin >= 0 && ssMin > srMin) {
                        srStr = String.format(Locale.US, "%02d:%02d", srMin / 60, srMin % 60);
                        ssStr = String.format(Locale.US, "%02d:%02d", ssMin / 60, ssMin % 60);
                        int doy = Calendar.getInstance().get(Calendar.DAY_OF_YEAR);
                        ctx.getSharedPreferences(PREF_FILE, Context.MODE_PRIVATE)
                                .edit()
                                .putInt(K_SUNRISE_MIN, srMin)
                                .putInt(K_SUNSET_MIN, ssMin)
                                .putInt(K_SUN_DOY, doy)
                                .apply();
                    }
                }
            }
            JSONObject cw = root.optJSONObject("current_weather");
            if (cw == null) return "";
            double rawTemp = cw.optDouble("temperature", Double.NaN);
            if (Double.isNaN(rawTemp)) return "";
            int temp = (int) Math.round(rawTemp);
            int code = cw.optInt("weathercode", 0);
            String cond = wmoCodeToChinese(code);

            JSONObject curExtra = root.optJSONObject("current");
            int feels = curExtra != null ? (int) Math.round(curExtra.optDouble("apparent_temperature", temp)) : temp;
            int hum = curExtra != null ? curExtra.optInt("relative_humidity_2m", 0) : 0;
            int wind = curExtra != null ? (int) Math.round(curExtra.optDouble("wind_speed_10m",
                    cw.optDouble("windspeed", 0.0))) : (int) Math.round(cw.optDouble("windspeed", 0.0));

            JSONArray normHourly = new JSONArray();
            JSONObject hourly = root.optJSONObject("hourly");
            if (hourly != null) {
                JSONArray hTime = hourly.optJSONArray("time");
                JSONArray hTemp = hourly.optJSONArray("temperature_2m");
                JSONArray hWmo = hourly.optJSONArray("weathercode");
                JSONArray hPop = hourly.optJSONArray("precipitation_probability");
                String curHourPrefix = String.format(Locale.US, "%04d-%02d-%02dT%02d",
                        Calendar.getInstance().get(Calendar.YEAR),
                        Calendar.getInstance().get(Calendar.MONTH) + 1,
                        Calendar.getInstance().get(Calendar.DAY_OF_MONTH),
                        Calendar.getInstance().get(Calendar.HOUR_OF_DAY));
                int startIdx = 0;
                if (hTime != null) {
                    for (int i = 0; i < hTime.length(); i++) {
                        String ts = hTime.optString(i, "");
                        if (ts.compareTo(curHourPrefix) >= 0) {
                            startIdx = i;
                            break;
                        }
                    }
                    int added = 0;
                    for (int i = startIdx; i < hTime.length() && added < 12; i++) {
                        String ts = hTime.optString(i, "");
                        int tIdx = ts.indexOf('T');
                        String hhmm = (tIdx >= 0 && ts.length() >= tIdx + 6) ? ts.substring(tIdx + 1, tIdx + 6) : ts;
                        JSONObject item = new JSONObject();
                        item.put("t", added == 0 ? "现在" : hhmm);
                        item.put("c", hTemp != null ? (int) Math.round(hTemp.optDouble(i, temp)) : temp);
                        item.put("w", hWmo != null ? hWmo.optInt(i, code) : code);
                        item.put("p", hPop != null ? hPop.optInt(i, 0) : 0);
                        normHourly.put(item);
                        added++;
                    }
                }
            }

            JSONArray normDaily = new JSONArray();
            if (daily != null) {
                JSONArray dTime = daily.optJSONArray("time");
                JSONArray dMax = daily.optJSONArray("temperature_2m_max");
                JSONArray dMin = daily.optJSONArray("temperature_2m_min");
                JSONArray dWmo = daily.optJSONArray("weathercode");
                JSONArray dPop = daily.optJSONArray("precipitation_probability_max");
                String[] weekCn = {"周日", "周一", "周二", "周三", "周四", "周五", "周六"};
                Calendar cal = Calendar.getInstance();
                if (dTime != null) {
                    for (int i = 0; i < dTime.length() && i < 5; i++) {
                        String ds = dTime.optString(i, "");
                        String shortD = ds.length() >= 10 ? ds.substring(5, 10).replace('-', '/') : ds;
                        String wd;
                        if (i == 0) wd = "今天";
                        else if (i == 1) wd = "明天";
                        else {
                            Calendar dc = (Calendar) cal.clone();
                            dc.add(Calendar.DAY_OF_YEAR, i);
                            wd = weekCn[dc.get(Calendar.DAY_OF_WEEK) - 1];
                        }
                        JSONObject item = new JSONObject();
                        item.put("d", shortD);
                        item.put("wd", wd);
                        item.put("min", dMin != null ? (int) Math.round(dMin.optDouble(i, temp)) : temp);
                        item.put("max", dMax != null ? (int) Math.round(dMax.optDouble(i, temp)) : temp);
                        item.put("w", dWmo != null ? dWmo.optInt(i, code) : code);
                        item.put("p", dPop != null ? dPop.optInt(i, 0) : 0);
                        normDaily.put(item);
                    }
                }
            }

            JSONObject snap = new JSONObject();
            snap.put("city", (cityLabel == null || cityLabel.isEmpty()) ? "当前位置" : cityLabel);
            snap.put("temp", temp);
            snap.put("cond", cond);
            snap.put("wmo", code);
            snap.put("feels", feels);
            snap.put("hum", hum);
            snap.put("wind", wind);
            snap.put("sr", srStr);
            snap.put("ss", ssStr);
            snap.put("hourly", normHourly);
            snap.put("daily", normDaily);
            ctx.getSharedPreferences(PREF_FILE, Context.MODE_PRIVATE)
                    .edit()
                    .putString(K_WEATHER_FORECAST_JSON, snap.toString())
                    .putLong(K_WEATHER_FORECAST_TIME, System.currentTimeMillis())
                    .apply();

            return temp + "° " + cond;
        } catch (Throwable ignored) {
            return "";
        }
    }

    private static int parseIsoTimeMinutes(String iso) {
        if (iso == null) return -1;
        int tIdx = iso.indexOf('T');
        if (tIdx < 0 || iso.length() < tIdx + 6) return -1;
        try {
            int hh = Integer.parseInt(iso.substring(tIdx + 1, tIdx + 3));
            int mm = Integer.parseInt(iso.substring(tIdx + 4, tIdx + 6));
            return hh * 60 + mm;
        } catch (Throwable ignored) {
            return -1;
        }
    }

    static int[] getSunriseSunsetMinutes(Context ctx) {
        Calendar cal = Calendar.getInstance();
        int doy = cal.get(Calendar.DAY_OF_YEAR);
        if (ctx != null) {
            SharedPreferences sp = ctx.getSharedPreferences(PREF_FILE, Context.MODE_PRIVATE);
            if (sp.getInt(K_SUN_DOY, -1) == doy) {
                int sr = sp.getInt(K_SUNRISE_MIN, -1);
                int ss = sp.getInt(K_SUNSET_MIN, -1);
                if (sr >= 0 && ss > sr) return new int[]{sr, ss};
            }
        }
        double tzHours = TimeZone.getDefault().getOffset(cal.getTimeInMillis()) / 3600000.0;
        double lat = 30.0;
        double lon = tzHours * 15.0;
        if (ctx != null && hasLocationPermission(ctx)) {
            Location loc = getBestLastKnownLocation(ctx);
            if (loc != null) {
                lat = loc.getLatitude();
                lon = loc.getLongitude();
            }
        }
        return computeAstronomicalSunTimes(doy, lat, lon, tzHours);
    }

    private static int[] computeAstronomicalSunTimes(int doy, double lat, double lon, double tzHours) {
        double gamma = 2.0 * Math.PI / 365.0 * (doy - 1);
        double eqTime = 229.18 * (0.000075 + 0.001868 * Math.cos(gamma)
                - 0.032077 * Math.sin(gamma)
                - 0.014615 * Math.cos(2 * gamma)
                - 0.040849 * Math.sin(2 * gamma));
        double decl = 0.006918 - 0.399912 * Math.cos(gamma) + 0.070257 * Math.sin(gamma)
                - 0.006758 * Math.cos(2 * gamma) + 0.000907 * Math.sin(2 * gamma)
                - 0.002697 * Math.cos(3 * gamma) + 0.00148 * Math.sin(3 * gamma);
        double latRad = Math.toRadians(Math.max(-65.0, Math.min(65.0, lat)));
        double zenith = Math.toRadians(90.833);
        double cosHa = (Math.cos(zenith) / (Math.cos(latRad) * Math.cos(decl))) - Math.tan(latRad) * Math.tan(decl);
        cosHa = Math.max(-0.99, Math.min(0.99, cosHa));
        double haDeg = Math.toDegrees(Math.acos(cosHa));
        double sunriseUtc = 720.0 - 4.0 * (lon + haDeg) - eqTime;
        double sunsetUtc = 720.0 - 4.0 * (lon - haDeg) - eqTime;
        int sr = Math.max(240, Math.min(600, (int) Math.round(sunriseUtc + tzHours * 60.0)));
        int ss = Math.max(900, Math.min(1320, (int) Math.round(sunsetUtc + tzHours * 60.0)));
        return new int[]{sr, ss};
    }

    static int getSolarPhase(Context ctx) {
        int[] sun = getSunriseSunsetMinutes(ctx);
        Calendar cal = Calendar.getInstance();
        int nowMin = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE);
        int sr = sun[0];
        int ss = sun[1];
        if (nowMin >= sr - 40 && nowMin <= sr + 45) return SOLAR_SUNRISE;
        if (nowMin > sr + 45 && nowMin < ss - 45) return SOLAR_DAY;
        if (nowMin >= ss - 45 && nowMin <= ss + 40) return SOLAR_SUNSET;
        return SOLAR_NIGHT;
    }

    static String formatSunWindow(Context ctx) {
        int[] sun = getSunriseSunsetMinutes(ctx);
        return String.format(Locale.US, "日出 %02d:%02d · 日落 %02d:%02d",
                sun[0] / 60, sun[0] % 60, sun[1] / 60, sun[1] % 60);
    }

    private static String fetchFromWttrFallback() {
        try {
            String body = httpGet("https://wttr.in/?format=j1&lang=zh", 7000);
            if (body == null || body.isEmpty()) return "";
            JSONObject root = new JSONObject(body);
            JSONArray curArr = root.optJSONArray("current_condition");
            if (curArr == null || curArr.length() == 0) return "";
            JSONObject cur = curArr.getJSONObject(0);
            String tempC = cur.optString("temp_C", "").trim();
            String cond = "";
            JSONArray zhArr = cur.optJSONArray("lang_zh");
            if (zhArr != null && zhArr.length() > 0) {
                cond = zhArr.getJSONObject(0).optString("value", "").trim();
            }
            if (cond.isEmpty() || containsAsciiLetters(cond)) {
                String eng = cond;
                JSONArray descArr = cur.optJSONArray("weatherDesc");
                if (descArr != null && descArr.length() > 0) {
                    String descVal = descArr.getJSONObject(0).optString("value", "");
                    if (!descVal.isEmpty()) eng = descVal;
                }
                if (!eng.isEmpty()) {
                    cond = englishCondToChinese(eng);
                }
            }
            cond = simplifyCondition(cond);
            if (!tempC.isEmpty() && !cond.isEmpty()) return tempC + "° " + cond;
            if (!tempC.isEmpty()) return tempC + "°";
            return "";
        } catch (Throwable ignored) {
            return "";
        }
    }

    private static boolean containsAsciiLetters(String s) {
        if (s == null) return false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if ((c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z')) return true;
        }
        return false;
    }

    private static String httpGet(String urlStr, int timeoutMs) throws Exception {
        HttpURLConnection conn = null;
        try {
            URL url = new URL(urlStr);
            conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(timeoutMs);
            conn.setReadTimeout(timeoutMs);
            conn.setRequestProperty("User-Agent", "NiagaraLocal/2.3.0");
            if (conn.getResponseCode() != 200) return "";
            StringBuilder sb = new StringBuilder();
            try (BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream(), "UTF-8"))) {
                String line;
                while ((line = br.readLine()) != null) {
                    sb.append(line);
                }
            }
            return sb.toString();
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    static String wmoCodeToChinese(int code) {
        if (code == 0) return "晴";
        if (code == 1 || code == 2) return "多云";
        if (code == 3) return "阴";
        if (code == 45 || code == 48) return "雾";
        if (code >= 51 && code <= 57) return "小雨";
        if (code == 61 || code == 80) return "小雨";
        if (code == 63 || code == 81) return "中雨";
        if (code == 65 || code == 82) return "大雨";
        if (code >= 66 && code <= 67) return "冻雨";
        if (code >= 71 && code <= 77) return "雪";
        if (code >= 85 && code <= 86) return "阵雪";
        if (code >= 95) return "雷雨";
        return "多云";
    }

    private static String englishCondToChinese(String s) {
        if (s == null) return "多云";
        String l = s.toLowerCase(Locale.ROOT);
        if (l.contains("thunder")) return "雷雨";
        if (l.contains("snow")) return "雪";
        if (l.contains("rain") || l.contains("drizzle") || l.contains("shower")) return "雨";
        if (l.contains("fog") || l.contains("mist") || l.contains("haze")) return "雾";
        if (l.contains("overcast")) return "阴";
        if (l.contains("cloud")) return "多云";
        if (l.contains("sun") || l.contains("clear")) return "晴";
        return "多云";
    }

    private static String simplifyCondition(String cond) {
        if (cond == null) return "";
        String c = cond.trim();
        if (c.contains("雷")) return "雷雨";
        if (c.contains("雪")) return "雪";
        if (c.contains("暴雨")) return "暴雨";
        if (c.contains("大雨")) return "大雨";
        if (c.contains("中雨")) return "中雨";
        if (c.contains("小雨") || c.contains("阵雨") || c.contains("雨")) return "小雨";
        if (c.contains("霾") || c.contains("雾")) return "雾";
        if (c.contains("阴")) return "阴";
        if (c.contains("多云") || c.contains("少云") || c.contains("云")) return "多云";
        if (c.contains("晴")) return "晴";
        if (c.length() > 3) return c.substring(0, 3);
        return c;
    }
}
