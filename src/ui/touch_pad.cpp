#include "ui/touch_pad.h"

#include <algorithm>
#include <cmath>
#ifdef __ANDROID__
#include <jni.h>
#endif

#include <rex/cvar.h>
#include <rex/logging.h>
#include <rex/ui/ui_event.h>
#include <rex/ui/window.h>

REXCVAR_DEFINE_DOUBLE(fm4_touch_scale, 1.0, "Input", "On-screen gamepad scale");
REXCVAR_DEFINE_DOUBLE(fm4_touch_opacity, 1.0, "Input", "On-screen gamepad opacity");
REXCVAR_DEFINE_DOUBLE(fm4_steer_sens, 1.0, "Input", "On-screen steering sensitivity");
REXCVAR_DEFINE_BOOL(fm4_gyro_steer, false, "Input", "Enable gyroscope tilt steering");
REXCVAR_DEFINE_DOUBLE(fm4_gyro_sens, 1.0, "Input", "Gyroscope steering sensitivity");
REXCVAR_DEFINE_STRING(fm4_touch_layout, "standard", "Input",
                      "On-screen touch layout: standard or manual");
REXCVAR_DEFINE_STRING(fm4_touch_controls, "auto", "Input",
                      "On-screen Xbox touch controls: auto, on, or off");

namespace fm4_static_recomp::ui {
namespace {

using rex::input::DeviceId;
using rex::X_RESULT;
using rex::X_STATUS;

constexpr DeviceId kTouchDevice = static_cast<DeviceId>(0x54434850);
constexpr auto kVisibleAfterTouch = std::chrono::seconds(20);
constexpr float kStickTravel = 0.11f;

class TouchPadDriver final : public rex::input::InputDriver {
 public:
  explicit TouchPadDriver(TouchPad& pad) : InputDriver(nullptr, 0), pad_(pad) {}
  X_STATUS Setup() override { return X_STATUS_SUCCESS; }
  void EnumerateDevices(std::vector<rex::input::DeviceInfo>& out) override {
    rex::input::DeviceInfo info;
    info.id = kTouchDevice;
    info.name = "Touch screen controls";
    info.synthetic = true;
    out.push_back(std::move(info));
  }
  X_RESULT GetDeviceState(DeviceId id, rex::input::X_INPUT_STATE* out) override {
    if (id != kTouchDevice) return X_ERROR_DEVICE_NOT_CONNECTED;
    if (out) {
      *out = {};
      out->gamepad = pad_.State();
      out->packet_number = ++packet_;
    }
    return X_ERROR_SUCCESS;
  }
  X_RESULT GetDeviceCapabilities(DeviceId id, uint32_t,
                                 rex::input::X_INPUT_CAPABILITIES* out) override {
    if (id != kTouchDevice) return X_ERROR_DEVICE_NOT_CONNECTED;
    if (out) {
      *out = {};
      out->type = 1;
      out->sub_type = 1;
      out->gamepad.buttons = UINT16_MAX;
      out->gamepad.left_trigger = UINT8_MAX;
      out->gamepad.right_trigger = UINT8_MAX;
      out->gamepad.thumb_lx = INT16_MAX;
      out->gamepad.thumb_ly = INT16_MAX;
    }
    return X_ERROR_SUCCESS;
  }
  X_RESULT SetDeviceVibration(DeviceId id, rex::input::X_INPUT_VIBRATION*) override {
    return id == kTouchDevice ? X_ERROR_SUCCESS : X_ERROR_DEVICE_NOT_CONNECTED;
  }
  X_RESULT GetDeviceKeystroke(DeviceId id, uint32_t, rex::input::X_INPUT_KEYSTROKE*) override {
    return id == kTouchDevice ? X_ERROR_EMPTY : X_ERROR_DEVICE_NOT_CONNECTED;
  }

 private:
  TouchPad& pad_;
  uint32_t packet_ = 0;
};

}  // namespace

TouchPad& TouchPad::Get() {
  static TouchPad pad;
  return pad;
}

const std::vector<TouchPad::Layout>& TouchPad::Controls() {
  static const std::vector<Layout> standard_controls = {
      {Control::kThrottle, "RT", 0.905f, 0.78f, 0.13f},
      {Control::kBrake, "LT", 0.745f, 0.84f, 0.10f},
      {Control::kA, "A", 0.83f, 0.52f, 0.075f},
      {Control::kB, "B", 0.93f, 0.43f, 0.075f},
      {Control::kX, "X", 0.73f, 0.43f, 0.075f},
      {Control::kY, "Y", 0.83f, 0.34f, 0.075f},
      {Control::kLeftBumper, "LB", 0.07f, 0.20f, 0.075f},
      {Control::kRightBumper, "RB", 0.93f, 0.20f, 0.075f},
      {Control::kBack, "BACK", 0.37f, 0.08f, 0.055f},
      {Control::kMenu, "MENU", 0.50f, 0.08f, 0.055f},
      {Control::kStart, "START", 0.63f, 0.08f, 0.055f},
  };
  static const std::vector<Layout> manual_controls = {
      {Control::kThrottle, "GAS", 0.915f, 0.80f, 0.125f},
      {Control::kBrake, "BRK", 0.765f, 0.84f, 0.105f},
      {Control::kB, "UP+", 0.925f, 0.50f, 0.090f},
      {Control::kX, "DN-", 0.790f, 0.56f, 0.085f},
      {Control::kA, "HB", 0.640f, 0.86f, 0.075f},
      {Control::kY, "REW", 0.860f, 0.31f, 0.068f},
      {Control::kLeftBumper, "CLU", 0.075f, 0.22f, 0.080f},
      {Control::kRightBumper, "CAM", 0.930f, 0.20f, 0.068f},
      {Control::kBack, "BACK", 0.37f, 0.08f, 0.055f},
      {Control::kMenu, "MENU", 0.50f, 0.08f, 0.055f},
      {Control::kStart, "START", 0.63f, 0.08f, 0.055f},
  };
  return REXCVAR_GET(fm4_touch_layout) == "manual" ? manual_controls : standard_controls;
}

std::unique_ptr<rex::input::InputDriver> TouchPad::CreateDriver() {
  return std::make_unique<TouchPadDriver>(*this);
}

void TouchPad::SetChangedCallback(std::function<void()> callback) {
  std::lock_guard lock(mutex_);
  changed_ = std::move(callback);
}

void TouchPad::SetMenuCallback(std::function<void()> callback) {
  std::lock_guard lock(mutex_);
  menu_callback_ = std::move(callback);
}

void TouchPad::SetSuspended(bool suspended) {
  {
    std::lock_guard lock(mutex_);
    if (suspended_ == suspended) return;
    suspended_ = suspended;
    if (suspended) fingers_.clear();
  }
  Changed();
}

void TouchPad::SetGyroSteer(float axis) {
  std::lock_guard lock(mutex_);
  gyro_steer_ = std::clamp(axis, -1.0f, 1.0f);
}

void TouchPad::Place(const Layout& control, float width, float height, float& x, float& y) const {
  const float safe_width = std::max(1.0f, width - safe_left_ - safe_right_);
  const float safe_height = std::max(1.0f, height - safe_top_ - safe_bottom_);
  x = safe_left_ + control.x * safe_width;
  y = safe_top_ + control.y * safe_height;
}

TouchPad::Control TouchPad::Hit(float x, float y, float width, float height) const {
  Control best = Control::kNone;
  float best_distance = 0.0f;
  const float sc = float(std::clamp(REXCVAR_GET(fm4_touch_scale), 0.7, 1.4));
  for (const Layout& control : Controls()) {
    float control_x, control_y;
    Place(control, width, height, control_x, control_y);
    const float dx = x - control_x;
    const float dy = y - control_y;
    const float reach = control.radius * height * sc * 1.25f;
    const float distance = std::sqrt(dx * dx + dy * dy);
    if (distance <= reach && (best == Control::kNone || distance < best_distance)) {
      best = control.control;
      best_distance = distance;
    }
  }
  if (best == Control::kNone && x < width * 0.45f && y > height * 0.35f) {
    return Control::kStick;
  }
  return best;
}

void TouchPad::OnTouchEvent(rex::ui::TouchEvent& e) {
  if (REXCVAR_GET(fm4_touch_controls) == "off") return;
  const auto* window = e.target();
  if (!window) return;
  const float width = float(window->GetActualPhysicalWidth());
  const float height = float(window->GetActualPhysicalHeight());
  if (width <= 0.0f || height <= 0.0f) return;
  std::function<void()> menu_cb;
  {
    std::lock_guard lock(mutex_);
    width_ = width;
    height_ = height;
    const auto insets = window->GetSafeAreaInsets();
    safe_left_ = float(insets.left);
    safe_top_ = float(insets.top);
    safe_right_ = float(insets.right);
    safe_bottom_ = float(insets.bottom);
    if (suspended_) return;
    last_touch_ = std::chrono::steady_clock::now();
    switch (e.action()) {
      case rex::ui::TouchEvent::Action::kDown: {
        Finger finger;
        finger.control = Hit(e.x(), e.y(), width, height);
        finger.origin_x = finger.x = e.x();
        finger.origin_y = finger.y = e.y();
        fingers_[e.pointer_id()] = finger;
        break;
      }
      case rex::ui::TouchEvent::Action::kMove: {
        auto it = fingers_.find(e.pointer_id());
        if (it != fingers_.end()) {
          it->second.x = e.x();
          it->second.y = e.y();
        }
        break;
      }
      case rex::ui::TouchEvent::Action::kUp: {
        auto it = fingers_.find(e.pointer_id());
        if (it != fingers_.end()) {
          if (it->second.control == Control::kMenu) menu_cb = menu_callback_;
          fingers_.erase(it);
        }
        break;
      }
      case rex::ui::TouchEvent::Action::kCancel:
        fingers_.erase(e.pointer_id());
        break;
    }
  }
  Changed();
  if (menu_cb) menu_cb();
}

void TouchPad::Changed() {
  std::function<void()> changed;
  {
    std::lock_guard lock(mutex_);
    changed = changed_;
  }
  if (changed) changed();
}

bool TouchPad::Visible() const {
  const std::string mode = REXCVAR_GET(fm4_touch_controls);
  if (mode == "off") return false;
  std::lock_guard lock(mutex_);
  if (mode == "on") return !suspended_;
  return !suspended_ && last_touch_ != std::chrono::steady_clock::time_point{} &&
         std::chrono::steady_clock::now() - last_touch_ < kVisibleAfterTouch;
}

rex::input::X_INPUT_GAMEPAD TouchPad::State() const {
  rex::input::X_INPUT_GAMEPAD pad = {};
  std::lock_guard lock(mutex_);
  if (suspended_) return pad;
  uint16_t buttons = 0;
  bool stick_held = false;
  for (const auto& [id, finger] : fingers_) {
    switch (finger.control) {
      case Control::kStick: {
        stick_held = true;
        const float travel = std::max(1.0f, kStickTravel * height_);
        const float sens = float(std::clamp(REXCVAR_GET(fm4_steer_sens), 0.5, 2.0));
        const float x = std::clamp(((finger.x - finger.origin_x) / travel) * sens, -1.0f, 1.0f);
        const float y = std::clamp(((finger.y - finger.origin_y) / travel) * sens, -1.0f, 1.0f);
        pad.thumb_lx = int16_t(x * 32767.0f);
        pad.thumb_ly = int16_t(-y * 32767.0f);
        break;
      }
      case Control::kThrottle: pad.right_trigger = 255; break;
      case Control::kBrake: pad.left_trigger = 255; break;
      case Control::kA: buttons |= rex::input::X_INPUT_GAMEPAD_A; break;
      case Control::kB: buttons |= rex::input::X_INPUT_GAMEPAD_B; break;
      case Control::kX: buttons |= rex::input::X_INPUT_GAMEPAD_X; break;
      case Control::kY: buttons |= rex::input::X_INPUT_GAMEPAD_Y; break;
      case Control::kLeftBumper: buttons |= rex::input::X_INPUT_GAMEPAD_LEFT_SHOULDER; break;
      case Control::kRightBumper: buttons |= rex::input::X_INPUT_GAMEPAD_RIGHT_SHOULDER; break;
      case Control::kBack: buttons |= rex::input::X_INPUT_GAMEPAD_BACK; break;
      case Control::kStart: buttons |= rex::input::X_INPUT_GAMEPAD_START; break;
      case Control::kMenu:
      case Control::kNone: break;
    }
  }
  if (!stick_held && REXCVAR_GET(fm4_gyro_steer)) {
    const float raw = gyro_steer_;
    const float dead = 0.03f;
    float shaped = 0.0f;
    if (std::abs(raw) > dead) {
      shaped = (raw - (raw > 0.0f ? dead : -dead)) / (1.0f - dead);
      const float gsens = float(std::clamp(REXCVAR_GET(fm4_gyro_sens), 0.4, 2.5));
      shaped = std::clamp(shaped * gsens, -1.0f, 1.0f);
    }
    pad.thumb_lx = int16_t(shaped * 32767.0f);
  }
  pad.buttons = buttons;
  return pad;
}

std::vector<TouchPad::Shape> TouchPad::Shapes(float width, float height) const {
  std::vector<Shape> shapes;
  std::lock_guard lock(mutex_);
  const float sc = float(std::clamp(REXCVAR_GET(fm4_touch_scale), 0.7, 1.4));
  for (const Layout& control : Controls()) {
    Shape shape;
    Place(control, width, height, shape.x, shape.y);
    shape.radius = control.radius * height * sc;
    shape.label = control.label;
    for (const auto& [id, finger] : fingers_) {
      shape.pressed |= finger.control == control.control;
    }
    shapes.push_back(std::move(shape));
  }
  Shape stick;
  stick.stick = true;
  Place({Control::kStick, "", 0.16f, 0.70f, kStickTravel}, width, height, stick.x, stick.y);
  stick.radius = kStickTravel * height * sc;
  stick.stick_x = stick.x;
  stick.stick_y = stick.y;
  bool held = false;
  for (const auto& [id, finger] : fingers_) {
    if (finger.control == Control::kStick) {
      held = true;
      stick.pressed = true;
      stick.x = finger.origin_x;
      stick.y = finger.origin_y;
      const float dx = finger.x - finger.origin_x, dy = finger.y - finger.origin_y;
      const float length = std::sqrt(dx * dx + dy * dy);
      const float scale = length > stick.radius ? stick.radius / length : 1.0f;
      stick.stick_x = stick.x + dx * scale;
      stick.stick_y = stick.y + dy * scale;
    }
  }
  if (!held && REXCVAR_GET(fm4_gyro_steer)) {
    const float gsens = float(std::clamp(REXCVAR_GET(fm4_gyro_sens), 0.4, 2.5));
    stick.stick_x = stick.x + std::clamp(gyro_steer_ * gsens, -1.0f, 1.0f) * stick.radius;
  }
  shapes.push_back(std::move(stick));
  return shapes;
}

}  // namespace fm4_static_recomp::ui

#ifdef __ANDROID__
extern "C" JNIEXPORT void JNICALL
Java_studio_deimos_fm4recomp_Fm4Activity_nativeSetGyroSteer(JNIEnv*, jclass, jfloat axis) {
  fm4_static_recomp::ui::TouchPad::Get().SetGyroSteer(axis);
}
#endif
