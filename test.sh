#!/bin/bash
set -eu
cd "$(dirname "$0")"
mkdir -p build/tests
javac -encoding UTF-8 -d build/tests src/cn/home/tvguard/Screen.java src/cn/home/tvguard/Session.java tests/ScreenTest.java tests/LockTest.java src/cn/home/tvguard/WatchTime.java src/cn/home/tvguard/Bindings.java src/cn/home/tvguard/LanServer.java src/cn/home/tvguard/RemoteControl.java src/cn/home/tvguard/PhoneServer.java tests/PhoneHarness.java tests/ControlHarness.java tests/PhoneLifetimeTest.java tests/WatchTest.java
java -cp build/tests cn.home.tvguard.ScreenTest
java -cp build/tests cn.home.tvguard.LockTest
java -cp build/tests cn.home.tvguard.PhoneLifetimeTest
java -cp build/tests cn.home.tvguard.WatchTest
