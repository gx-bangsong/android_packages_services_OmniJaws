About
-----
OmniJaws "Just another weather service"
is a minimized service to fetch weather data from OpenWeatherMap or Yahoo.

OpenWeatherMap API
http://openweathermap.org/current

IMPORTANT: please request your own API key from OpenWeatherMap at
https://openweathermap.org/appid#get
and enter it here
https://github.com/omnirom/android_packages_services_OmniJaws/blob/android-8.1/res/values/config.xml

Yahoo weather API
https://developer.yahoo.com/weather/

Thanks to the original creators and contributors of the LockClock app
https://github.com/CyanogenMod/android_packages_apps_LockClock

It provided a lot of insights and knowledge how to do this
Some parts of the code like the provider access have been taken
from it with minor modificatioons. Please check the file copyright
headers for the origins of the files.

If you already include LockClock with your ROM you should
consider if you really need this. The provider API is similiar
and you dont need two different providers.

The default condition icon pack has also been extracted from
LockClock

Client access
-----
Here is a client code example using the content provider
to access weather data
https://github.com/omnirom/android_packages_services_OmniJaws/blob/android-8.1/src/org/omnirom/omnijaws/client/OmniJawsClient.java

Broadcasts and content observers
-----
There are two ways to register for changes on weather data

Using ContentObserver on URI
```java
content://org.omnirom.omnijaws.provider/weather
```

Using broadcasts
```java
private static final String ACTION_BROADCAST = "org.omnirom.omnijaws.WEATHER_UPDATE";
private static final String ACTION_ERROR = "org.omnirom.omnijaws.WEATHER_ERROR";
```

Units
-----
Depending on the value of the metric setting the following units are used to display the weather

```code
Temperature:
metric = "C"
imperial = "F"

Wind speed:
metric = "km/h"
imperial = "mph"
```

Condition icon packs support
-----
add activity with action "org.omnirom.WeatherIconPack"
the name is used to defined the prefix for the image names
default should be .weather.

```xml
		<activity
			android:name=".weather_vclouds"
			android:label="LockClock (vclouds)" >
			<intent-filter>
				<action android:name="org.omnirom.WeatherIconPack" />

				<category android:name="android.intent.category.DEFAULT" />
			</intent-filter>
		</activity>
```

An example can be found here https://github.com/maxwen/WeatherIconSample


Icons:
Outline weather icon  set is used with permission from  http://emske.com/25-outline-weather-icons/


Standalone Android app and CI
-----------------------------

The ROM/system app remains built by the existing `Android.bp` target. A separate portable Gradle
flavor provides an independently installable standalone APK, without the ROM-only Axion or internal
OmniJaws framework APIs:

```sh
./gradlew :app:assembleStandaloneDebug
./gradlew :app:testStandaloneDebugUnitTest
```

The standalone flavor starts with Open-Meteo. China Weather (360) is optional, explicitly marked
unofficial, and automatically falls back to Open-Meteo if the endpoint cannot be used. See
`THIRD_PARTY_NOTICES.md` for endpoint, city-catalogue, and location-search notes.

The provisional standalone application ID is `org.omnirom.omnijaws.standalone`; it can be replaced
without changing the ROM package by passing `-PstandaloneApplicationId=<your.reverse.dns.id>`.

Calendar place suggestions are off by default. Enabling them requests `READ_CALENDAR`; only local
event locations and event times for the next seven days are read. Calendar event text is not sent to
weather or search services. If an event location has not already been saved, the user must manually
choose/search for coordinates before requesting weather or saving it.

GitHub Actions runs standalone unit tests and APK builds on pushes and pull requests, and runs a
Compose UI smoke test on an API 35 emulator. A `v*` tag builds and publishes a signed standalone APK.
For release signing, configure repository secrets `OMNIJAWS_KEYSTORE_BASE64`,
`OMNIJAWS_KEYSTORE_PASSWORD`, `OMNIJAWS_KEY_ALIAS`, and `OMNIJAWS_KEY_PASSWORD`. The Base64 secret
must contain the release JKS/PKCS12 keystore. Do not commit signing keys. Releases attach the
repository license, third-party notices, and the referenced GeometricWeatherFix license alongside
the APK.
