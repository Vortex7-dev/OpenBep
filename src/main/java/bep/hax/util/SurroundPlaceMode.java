package bep.hax.util;

public enum SurroundPlaceMode {
    Meteor,
    Grim,
    AirPlace,
    AirPlaceAll;

    private SurroundPlaceMode() {
    }

    public SurroundPlaceMode effective(boolean allowAirPlace) {
        return !allowAirPlace && this != Meteor ? Grim : this;
    }
}
