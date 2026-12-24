# What's new in Rainerr

Each release adds a section at the top: `## <version>` and one line per change, written for the people who use the app.
The release workflow publishes the section as the release notes, and the app shows it when an update is available and after it is installed.

## 1.2.0
- **Rain radar for the next two hours:** in the Netherlands and Belgium the rain countdown and the rain alerts now use KNMI's radar forecast, which sees where a shower is and where it is heading. Elsewhere, and whenever the radar is out of reach, the forecast model's 15-minute steps stay in use.
- **Your own KNMI key:** without one the radar is used while the app is open, through access that everyone shares. With a free key of your own, set under Settings, Forecast, it has its own quota and also feeds the rain alerts and widgets.

## 1.1.9
- **Sharper local forecasts:** Auto now asks for the best regional model by name: KNMI HARMONIE for the Netherlands and Belgium, Météo-France AROME for France and the UK Met Office for Britain and Ireland. Elsewhere it keeps Open-Meteo's best match, which also fills in what a regional model lacks, such as the later days and the chance of rain. In the Netherlands and Belgium the rain of the next three hours still comes from a model with real 15-minute steps.
- **See which model you get:** the bottom of the forecast names the model in use, not only "Auto".
- **Frosted glass in the rain:** on Android 13 and later the cards fog up: the sky and the rain behind them are blurred, and the drops and streaks on the glass show them sharp and upside down, as water clearing a wet window. Solid cards stay as they are.
- **Simpler settings:** the "Preview the raindrops" switch is gone; the drops show when it rains.

## 1.1.8
- **Drops that look like water:** the drops on the cards are larger and vary more in size, have uneven edges, a dark rim at the top and a bright crescent of light at the bottom. More of them run, and a running drop leaves a wet streak behind.
- **Preview the raindrops:** a new switch under Settings, Appearance shows the drops on the cards in any weather.

## 1.1.7
- **Real water on the cards:** in rain, drops land on the cards and grow. Heavy ones run down in short jerky stretches, take in the drops in their way and leave small beads behind. On Android 13 and later each drop bends the sky behind the card, as water on a window does.

## 1.1.6
- **Hide a detail tile:** hold a tile and tap Hide. The others slide into its place. Hold any tile to bring a hidden one back.
- **No more lonely tile:** every row is filled from edge to edge. An odd number of large tiles ends in a row of three smaller ones.
- **Models compared on rain too:** Model agreement now compares precipitation next to temperature. The card is smaller: a dot per model shows how close they are, and a tap opens the figures of each model.

## 1.1.5
- **Calmer detail tiles:** the tiles show the figure, its level and the scale. The explanation is hidden; tap a tile to open it, tap again to close it.
- **A better sky:** real cloud shapes that drift in two layers, soft sunbeams, banks of fog, lightning bolts, and at night a Milky Way with a shooting star now and then. Raindrops splash where they land.
- **No more dots behind the text:** the stars stop where the cards begin.
- **Livelier tiles:** the scales run up to their value when they come into view, the wind arrow swings into place, and explanations unfold smoothly. The motion follows "Animated sky" and the system's "Remove animations".

## 1.1.4
- **Clock widget opens your clock:** tapping the time opens the phone's clock app on its main screen, instead of whichever app handles alarms. Everywhere else, the footer included, a tap opens the weather.

## 1.1.3
- **Widgets stay current:** the widgets are drawn again on the hour, when the latest reading gets old and every 5 minutes while a rain countdown is on show. Before, a widget could show hours that had already passed, an old temperature or a countdown that had run out until the next refresh.
- **No more "41%" under a sun:** a day's chance of rain is shown only when some rain worth measuring is expected. Far ahead, the chance (how many forecast runs give a few drops) and the amount (from the main forecast) can disagree; such a day now reads "Most likely dry" with the chance in its details.
- **Night rain no longer spoils a riding day:** only rain and thunder from an hour before sunrise to two hours after sunset count for the riding tag. Rain that falls deep in the night leaves a dry, mild day good for riding.
- **Clearer riding setting:** "Darkness counts against a ride" is now "I ride only in daylight", and its description says what it does. Switched off, the whole day's rain counts.
- **Twilight riding, if you like:** a new "Include twilight" switch under "I ride only in daylight" lets the best riding hours start an hour before sunrise and run until two hours after sunset. Off by default.

## 1.1.2
- **Watch:** with Feels like on widgets switched on, the watch tile and the temperature complication show how warm it feels too.
- **Full day details when MET Norway stands in:** when Open-Meteo cannot be reached, opened days again show the wind direction, sunrise and sunset, and every day with hourly figures gets its chart, not only the first two.
- **Feels-like chart explained:** with Feels like on, the high and low on a day's chart read "feels 20°", so they no longer look wrong next to the measured 17° in the day's row.

## 1.1.1
- **Day details:** rain amounts of three-hour blocks side by side no longer print over each other.
- **Widgets:** a new switch in Settings, under Widgets, shows how warm it feels instead of the measured temperature.

## 1.1.0
- **Day details:** the chart of an opened day shows the sky, the temperature and the rain for every three hours along the top.
- **14-day forecast:** a rain amount under a day's icon stays centred and readable when no chance of rain is known.
- **Feels like:** the explanation moved from the hourly card to Settings, under Forecast, with a switch of its own.

## 1.0.0
- **Forecast:** the best model for your place, 14 days, 15-minute rain timing and agreement across 7 models.
- **Precipitation map:** animated radar for the past 2 hours.
- **Riding:** an optional Ride tag and a motorcycle route planner.
- **Alerts and widgets:** a rain countdown, a daily summary and four home screen widgets.
- **Watch:** a Wear OS app with a tile and complications.
- **Updates:** the app updates from its GitHub releases and shows what changed.
