using Toybox.Application;
using Toybox.Communications;
using Toybox.Lang;
using Toybox.WatchUi;

// Rest timer for the Fitness phone app. The phone sends a message each time a
// set is logged; this app counts down on the watch and buzzes at zero.
//
// Messages (a dictionary from the phone):
//   { "t" => "rest", "left" => seconds, "total" => seconds, "label" => "Bench press: set 2 of 3" }
//   { "t" => "clear" }   rest skipped, or the workout ended
//
// The phone sends seconds left, not a clock time, so the two clocks never need to agree.
class FitnessApp extends Application.AppBase {
    var view;

    function initialize() {
        AppBase.initialize();
        view = new RestView();
    }

    function onStart(state) {
        Communications.registerForPhoneAppMessages(method(:onPhoneMessage));
    }

    function onStop(state) {
        view.stopTimer();
    }

    function getInitialView() {
        return [view, new RestDelegate(view)];
    }

    function onPhoneMessage(msg) {
        var data = msg.data;
        if (!(data instanceof Lang.Dictionary)) {
            return;
        }
        var type = data["t"];
        if ("rest".equals(type)) {
            var left = data["left"];
            var total = data["total"];
            var label = data["label"];
            if (left != null) {
                view.startRest(left.toNumber(), total == null ? left.toNumber() : total.toNumber(), label == null ? "" : label.toString());
            }
        } else if ("clear".equals(type)) {
            view.clear();
        }
    }
}
