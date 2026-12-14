#pragma once

#include <chrono>
#include <cstdint>
#include <functional>
#include <map>
#include <memory>
#include <mutex>
#include <string>
#include <vector>

#include <rex/input/input.h>
#include <rex/input/input_driver.h>
#include <rex/ui/window_listener.h>

namespace fm4_static_recomp::ui {

class TouchPad final : public rex::ui::WindowInputListener {
 public:
  struct Shape {
    float x = 0.0f, y = 0.0f, radius = 0.0f;
    std::string label;
    bool pressed = false;
    bool stick = false;
    float stick_x = 0.0f, stick_y = 0.0f;
  };

  static TouchPad& Get();
  std::unique_ptr<rex::input::InputDriver> CreateDriver();
  void SetChangedCallback(std::function<void()> callback);
  void SetMenuCallback(std::function<void()> callback);
  void SetSuspended(bool suspended);
  void SetGyroSteer(float axis);
  void OnTouchEvent(rex::ui::TouchEvent& e) override;

  bool Visible() const;
  std::vector<Shape> Shapes(float width, float height) const;
  rex::input::X_INPUT_GAMEPAD State() const;

 private:
  enum class Control : uint8_t {
    kNone, kStick, kThrottle, kBrake, kA, kB, kX, kY,
    kLeftBumper, kRightBumper, kBack, kStart, kMenu,
  };
  struct Finger {
    Control control = Control::kNone;
    float origin_x = 0.0f, origin_y = 0.0f;
    float x = 0.0f, y = 0.0f;
  };
  struct Layout {
    Control control;
    const char* label;
    float x, y, radius;
  };

  static const std::vector<Layout>& Controls();
  void Place(const Layout& control, float width, float height, float& x, float& y) const;
  Control Hit(float x, float y, float width, float height) const;
  void Changed();

  mutable std::mutex mutex_;
  std::map<uint32_t, Finger> fingers_;
  float width_ = 0.0f, height_ = 0.0f;
  float safe_left_ = 0.0f, safe_top_ = 0.0f, safe_right_ = 0.0f, safe_bottom_ = 0.0f;
  float gyro_steer_ = 0.0f;
  bool suspended_ = false;
  std::chrono::steady_clock::time_point last_touch_{};
  std::function<void()> changed_;
  std::function<void()> menu_callback_;
};

}  // namespace fm4_static_recomp::ui
