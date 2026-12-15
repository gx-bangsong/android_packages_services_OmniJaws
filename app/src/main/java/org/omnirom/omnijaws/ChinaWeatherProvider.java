/*
 * Copyright (C) 2026 The OmniROM Project
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 2 of the License, or
 * (at your option) any later version.
 */
package org.omnirom.omnijaws;

import android.content.Context;
import android.location.Location;
import android.text.TextUtils;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.omnirom.omnijaws.WeatherInfo.DayForecast;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TimeZone;

/**
 * Coordinate-based adapter for the no-user-key China endpoint used by GeometricWeatherFix.
 * The endpoint and city IDs are third-party and unofficial; see THIRD_PARTY_NOTICES.md.
 */
public class ChinaWeatherProvider extends AbstractWeatherProvider {
    private static final String TAG = "ChinaWeatherProvider";
    private static final String URL_WEATHER = "https://tqapi.mobile.360.cn/v4/%s.json";
    private static final String CITY_CATALOG = "china_weather_cities.json";
    private static final float MAX_CITY_DISTANCE_KM = 180f;
    private static volatile List<City> sCityCache;

    public ChinaWeatherProvider(Context context) {
        super(context);
    }

    @Override
    public WeatherInfo getCustomWeather(String id, boolean metric) {
        if (TextUtils.isEmpty(id)) return null;
        String cityId = id.trim();
        City city = null;
        if (!cityId.matches("\\d{9}")) {
            double[] coordinates = parseCoordinates(cityId);
            if (coordinates == null) return null;
            city = findNearestCity(coordinates[0], coordinates[1]);
            if (city == null) return null;
            cityId = city.cityId;
        } else {
            city = findCityById(cityId);
        }
        return requestWeather(id, cityId, city, metric);
    }

    @Override
    public WeatherInfo getLocationWeather(Location location, boolean metric) {
        if (location == null) return null;
        City city = findNearestCity(location.getLatitude(), location.getLongitude());
        if (city == null) return null;
        String id = String.format(Locale.US, PART_COORDINATES,
                location.getLatitude(), location.getLongitude());
        return requestWeather(id, city.cityId, city, metric);
    }

    private WeatherInfo requestWeather(String selection, String cityId, City city, boolean metric) {
        String response = retrieve(String.format(Locale.US, URL_WEATHER, cityId));
        if (response == null) return null;
        try {
            JSONObject root = new JSONObject(response);
            JSONObject realtime = root.optJSONObject("realtime");
            JSONObject weatherNow = realtime == null ? null : realtime.optJSONObject("weather");
            if (realtime == null || weatherNow == null) {
                Log.w(TAG, "Weather response has no realtime data for city " + cityId);
                return null;
            }

            float temperatureC = parseFloat(weatherNow.optString("temperature"), Float.NaN);
            if (!Float.isFinite(temperatureC)) return null;
            float feelsLikeC = parseFloat(realtime.optString("feelslike_c"), Float.NaN);
            float windMetersPerSecond = parseFloat(
                    realtime.optJSONObject("wind") == null ? null
                            : realtime.optJSONObject("wind").optString("windspeed"), 0f);
            String windDirectionText = realtime.optJSONObject("wind") == null ? ""
                    : realtime.optJSONObject("wind").optString("direct", "");
            float humidity = parseFloat(weatherNow.optString("humidity"), Float.NaN);
            float pressure = parseFloat(realtime.optString("pressure"), Float.NaN);
            String condition = weatherNow.optString("info", "");
            int conditionCode = mapIconToConditionCode(weatherNow.optString("img", ""), condition);

            String cityName = resolveCityName(selection, city);
            float temperature = convertTemperature(temperatureC, metric);
            float windSpeed = windMetersPerSecond * (metric ? 3.6f : 2.2369363f);
            WeatherInfo info = new WeatherInfo(mContext,
                    selection,
                    cityName,
                    condition,
                    conditionCode,
                    temperature,
                    humidity,
                    windSpeed,
                    windDirectionDegrees(windDirectionText),
                    metric,
                    parseDailyForecasts(root.optJSONArray("weather"), metric),
                    System.currentTimeMillis());

            if (Float.isFinite(feelsLikeC)) {
                info.setFeelsLike(convertTemperature(feelsLikeC, metric));
            }
            if (Float.isFinite(pressure)) info.setPressure(pressure);
            info.setHourlyForecasts(parseHourlyForecasts(root.optJSONArray("hourly_forecast"), metric));
            return info;
        } catch (JSONException | RuntimeException e) {
            Log.w(TAG, "Received malformed China weather data for city " + cityId, e);
            return null;
        }
    }

    private String resolveCityName(String selection, City city) {
        if (Config.isCustomLocation(mContext)) {
            String configuredName = Config.getLocationName(mContext);
            if (!TextUtils.isEmpty(configuredName)) return configuredName;
        }
        if (city != null) return city.getDisplayName();
        String locality = getWeatherDataLocality(selection);
        return TextUtils.isEmpty(locality) ? mContext.getString(R.string.omnijaws_city_unkown) : locality;
    }

    private ArrayList<DayForecast> parseDailyForecasts(JSONArray daily, boolean metric) {
        ArrayList<DayForecast> result = new ArrayList<>();
        Set<String> seenDates = new HashSet<>();
        Calendar chinaClock = Calendar.getInstance(TimeZone.getTimeZone("Asia/Shanghai"));
        java.text.SimpleDateFormat dateFormat = new java.text.SimpleDateFormat("yyyy-MM-dd", Locale.US);
        dateFormat.setTimeZone(chinaClock.getTimeZone());
        String today = dateFormat.format(chinaClock.getTime());
        if (daily != null) {
            for (int i = 0; i < daily.length(); i++) {
                JSONObject day = daily.optJSONObject(i);
                if (day == null) continue;
                String date = day.optString("date", "");
                if (TextUtils.isEmpty(date) || date.compareTo(today) < 0 || !seenDates.add(date)) continue;
                JSONObject info = day.optJSONObject("info");
                if (info == null) continue;
                // The China endpoint encodes half-day values as arrays: [icon, condition, temp, ...].
                JSONArray rawDay = info.optJSONArray("day");
                JSONArray rawNight = info.optJSONArray("night");
                if (rawDay == null || rawNight == null || rawDay.length() < 3 || rawNight.length() < 3) {
                    continue;
                }

                float dayTempC = parseFloat(rawDay.optString(2), Float.NaN);
                float nightTempC = parseFloat(rawNight.optString(2), Float.NaN);
                if (!Float.isFinite(dayTempC) || !Float.isFinite(nightTempC)) continue;
                float low = convertTemperature(Math.min(dayTempC, nightTempC), metric);
                float high = convertTemperature(Math.max(dayTempC, nightTempC), metric);
                String condition = rawDay.optString(1, "");
                int code = mapIconToConditionCode(rawDay.optString(0, ""), condition);
                result.add(new DayForecast(low, high, condition, code, date, metric));
                if (result.size() >= 7) break;
            }
        }

        while (result.size() < 5) {
            result.add(new DayForecast(Float.NaN, Float.NaN, "", -1, "NaN", metric));
        }
        return result;
    }

    private ArrayList<WeatherInfo.HourlyForecast> parseHourlyForecasts(JSONArray hourly, boolean metric) {
        ArrayList<WeatherInfo.HourlyForecast> result = new ArrayList<>();
        if (hourly == null) return result;

        Calendar clock = Calendar.getInstance(TimeZone.getTimeZone("Asia/Shanghai"));
        long now = System.currentTimeMillis();
        int previousHour = -1;
        int startingHour = clock.get(Calendar.HOUR_OF_DAY);
        for (int i = 0; i < hourly.length() && result.size() < 24; i++) {
            JSONObject item = hourly.optJSONObject(i);
            if (item == null) continue;
            int hour = parseInt(item.optString("hour"), -1);
            float tempC = parseFloat(item.optString("temperature"), Float.NaN);
            if (hour < 0 || hour > 23 || !Float.isFinite(tempC)) continue;

            if (previousHour >= 0 && hour < previousHour) {
                clock.add(Calendar.DATE, 1);
            }
            if (previousHour < 0 && hour < startingHour && startingHour - hour > 6) {
                clock.add(Calendar.DATE, 1);
            }
            clock.set(Calendar.HOUR_OF_DAY, hour);
            clock.set(Calendar.MINUTE, 0);
            clock.set(Calendar.SECOND, 0);
            clock.set(Calendar.MILLISECOND, 0);
            long timestamp = clock.getTimeInMillis();
            previousHour = hour;
            if (timestamp < now - 60L * 60L * 1000L) continue;

            String condition = item.optString("info", "");
            String windText = item.optString("wind_speed", "");
            float wind = parseFloat(windText, Float.NaN) * (metric ? 3.6f : 2.2369363f);
            result.add(new WeatherInfo.HourlyForecast(
                    convertTemperature(tempC, metric),
                    mapIconToConditionCode(item.optString("img", ""), condition),
                    condition,
                    timestamp,
                    Float.NaN,
                    wind,
                    metric));
        }
        return result;
    }

    private List<City> getCities() {
        List<City> cached = sCityCache;
        if (cached != null) return cached;
        synchronized (ChinaWeatherProvider.class) {
            if (sCityCache != null) return sCityCache;
            try (InputStream input = mContext.getAssets().open(CITY_CATALOG);
                 ByteArrayOutputStream output = new ByteArrayOutputStream()) {
                byte[] buffer = new byte[8192];
                int count;
                while ((count = input.read(buffer)) >= 0) output.write(buffer, 0, count);
                JSONArray rows = new JSONArray(output.toString(StandardCharsets.UTF_8.name()));
                ArrayList<City> cities = new ArrayList<>(rows.length());
                for (int i = 0; i < rows.length(); i++) {
                    JSONObject row = rows.optJSONObject(i);
                    if (row == null) continue;
                    City city = new City(
                            row.optString("cityId", ""),
                            row.optString("province", ""),
                            row.optString("city", ""),
                            row.optString("district", ""),
                            parseDouble(row.optString("latitude"), Double.NaN),
                            parseDouble(row.optString("longitude"), Double.NaN));
                    if (!TextUtils.isEmpty(city.cityId) && Double.isFinite(city.latitude)
                            && Double.isFinite(city.longitude)) {
                        cities.add(city);
                    }
                }
                sCityCache = Collections.unmodifiableList(cities);
            } catch (Exception e) {
                Log.e(TAG, "Cannot load China city-ID catalogue", e);
                sCityCache = Collections.emptyList();
            }
            return sCityCache;
        }
    }

    private City findNearestCity(double latitude, double longitude) {
        // The source is for China. Avoid returning a random border city for locations elsewhere.
        if (latitude < 15.0 || latitude > 55.5 || longitude < 72.0 || longitude > 136.5) return null;
        City nearest = null;
        float bestDistance = Float.MAX_VALUE;
        float[] distance = new float[1];
        for (City city : getCities()) {
            Location.distanceBetween(latitude, longitude, city.latitude, city.longitude, distance);
            if (distance[0] < bestDistance) {
                bestDistance = distance[0];
                nearest = city;
            }
        }
        return bestDistance <= MAX_CITY_DISTANCE_KM * 1000f ? nearest : null;
    }

    private City findCityById(String cityId) {
        for (City city : getCities()) {
            if (city.cityId.equals(cityId)) return city;
        }
        return null;
    }

    private static double[] parseCoordinates(String id) {
        try {
            int latStart = id.indexOf("lat=");
            int lonStart = id.indexOf("lon=");
            if (latStart < 0 || lonStart < 0) return null;
            latStart += 4;
            int latEnd = id.indexOf('&', latStart);
            if (latEnd < 0) latEnd = id.length();
            return new double[] {
                    Double.parseDouble(id.substring(latStart, latEnd)),
                    Double.parseDouble(id.substring(lonStart + 4))
            };
        } catch (Exception e) {
            return null;
        }
    }

    private static float convertTemperature(float celsius, boolean metric) {
        return metric ? celsius : celsius * 1.8f + 32f;
    }

    private static float parseFloat(String value, float fallback) {
        try {
            if (TextUtils.isEmpty(value)) return fallback;
            return Float.parseFloat(value.trim());
        } catch (Exception e) {
            return fallback;
        }
    }

    private static double parseDouble(String value, double fallback) {
        try {
            if (TextUtils.isEmpty(value)) return fallback;
            return Double.parseDouble(value.trim());
        } catch (Exception e) {
            return fallback;
        }
    }

    private static int parseInt(String value, int fallback) {
        try {
            if (TextUtils.isEmpty(value)) return fallback;
            return Integer.parseInt(value.trim());
        } catch (Exception e) {
            return fallback;
        }
    }

    private static int windDirectionDegrees(String direction) {
        if (TextUtils.isEmpty(direction)) return 0;
        String value = direction.trim();
        String[] points = {"东北", "东南", "西南", "西北", "北", "东", "南", "西"};
        int[] degrees = {45, 135, 225, 315, 0, 90, 180, 270};
        for (int i = 0; i < points.length; i++) {
            if (value.startsWith(points[i])) return degrees[i];
        }
        return 0;
    }

    private static int mapIconToConditionCode(String icon, String condition) {
        String code = icon == null ? "" : icon.trim();
        switch (code) {
            case "0": case "00": return 32;
            case "1": case "01": return 30;
            case "3": case "7": case "8": case "9": case "03": case "07":
            case "08": case "09": case "10": case "11": case "12": case "21":
            case "22": case "23": case "24": case "25": return 11;
            case "4": case "04": return 4;
            case "5": case "05": return 17;
            case "6": case "06": case "19": return 18;
            case "13": case "14": case "15": case "16": case "17": case "26":
            case "27": case "28": return 14;
            case "18": case "32": case "49": case "57": return 20;
            case "20": case "29": case "30": return 24;
            case "53": case "54": case "55": case "56": return 21;
            default:
                String text = condition == null ? "" : condition;
                if (text.contains("雷")) return 4;
                if (text.contains("雪")) return 14;
                if (text.contains("雨") || text.contains("阵雨")) return 11;
                if (text.contains("雾") || text.contains("霾")) return 20;
                if (text.contains("晴")) return 32;
                if (text.contains("风")) return 24;
                if (text.contains("云")) return 30;
                return -1;
        }
    }

    @Override
    public boolean shouldRetry() {
        return false;
    }

    private static final class City {
        final String cityId;
        final String province;
        final String city;
        final String district;
        final double latitude;
        final double longitude;

        City(String cityId, String province, String city, String district,
             double latitude, double longitude) {
            this.cityId = cityId;
            this.province = province;
            this.city = city;
            this.district = district;
            this.latitude = latitude;
            this.longitude = longitude;
        }

        String getDisplayName() {
            if (TextUtils.isEmpty(district) || "无".equals(district) || district.equals(city)) {
                return city;
            }
            return city + " · " + district;
        }
    }
}
