# Third-party data and service notices

## Chinese weather city-ID catalogue

`app/src/main/assets/china_weather_cities.json` is a compacted redistribution of `app/src/main/assets/city_list.txt` from [ouomi/GeometricWeatherFix](https://github.com/ouomi/GeometricWeatherFix), branch `FixFrom3.013` (reviewed upstream commit `e8af6651d2c145ba0f00b69e0ce2caa320a592bb`). The upstream repository's root `LICENSE` is the GNU LGPL v3; a copy is included as `THIRD_PARTY_LICENSES_GeometricWeatherFix-LGPL-3.0.txt`. The city file has no separate per-file license or provenance notice, so its independent data rights should be confirmed before distributing the APK. The catalogue is used locally to select the nearest supported city ID. No event locations or calendar data are sent to this catalogue or weather service.

## China weather endpoint

The optional China Weather provider follows the no-user-key endpoint used by GeometricWeatherFix: `https://tqapi.mobile.360.cn/v4/{city_id}.json`. It is a third-party, unofficial endpoint and may change, rate-limit, or stop working without notice. It is not represented as an official China Meteorological Administration or weather.com.cn API. In the standalone build, Open-Meteo is automatically used if this endpoint is unavailable; both providers can also be selected independently. The ROM build retains its existing provider selection and Open-Meteo option.

## Open-Meteo

The standalone build uses Open-Meteo's public forecast API without an API key. Its forecast data is subject to the service's terms and attribution requirements; the app labels Open-Meteo as the source in the standalone UI.

## Location search

When a user explicitly searches for a place, the standalone location picker sends that typed search query to GeoNames to resolve coordinates. Calendar event location text is never passed to the search service: an unmatched calendar suggestion asks the user to choose/search for a place manually. Calendar event locations are queried from the on-device calendar only after the optional calendar feature is enabled and permission is granted.
