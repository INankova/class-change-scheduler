package com.classchange.web;

import java.util.UUID;

record RoomChoice(UUID roomId, String code, int capacity, boolean free, boolean tight,
                  String said) {
}
