// Copyright (c) 2026, i2kiselev
// BSD 3-Clause License: see LICENSE in the repository root.
#include "vulkan_log_filter.h"

#include <cctype>
#include <memory>
#include <mutex>
#include <unordered_map>
#include <utility>
#include <vector>

#include <rex/logging.h>
#include <spdlog/sinks/sink.h>

namespace fm4_static_recomp {

namespace {

constexpr std::string_view kQualcommWarningPrefix = "VKDBGUTILWARN";

// Passes every GPU line to the sink it wraps, except a repeated one
// (RepeatedGpuLineKind) past the first kRepeatedVulkanWarningsKept.
class RepeatedWarningFilterSink final : public spdlog::sinks::sink {
 public:
  explicit RepeatedWarningFilterSink(spdlog::sink_ptr inner) : inner_(std::move(inner)) {}

  void log(const spdlog::details::log_msg& msg) override {
    const std::string_view payload(msg.payload.data(), msg.payload.size());
    const std::string_view id = RepeatedGpuLineKind(payload);
    if (!id.empty()) {
      std::size_t seen;
      {
        std::lock_guard lock(mutex_);
        seen = ++counts_[std::string(id)];
      }
      if (seen > kRepeatedVulkanWarningsKept + 1) {
        return;
      }
      if (seen == kRepeatedVulkanWarningsKept + 1) {
        const std::string note = "GPU log: \"" + std::string(id) + "\" repeated " +
                                 std::to_string(kRepeatedVulkanWarningsKept) +
                                 " times: further ones are left out of the log";
        spdlog::details::log_msg summary(msg.time, msg.source, msg.logger_name, msg.level,
                                         spdlog::string_view_t(note.data(), note.size()));
        summary.thread_id = msg.thread_id;
        inner_->log(summary);
        return;
      }
    }
    inner_->log(msg);
  }
  void flush() override { inner_->flush(); }
  void set_pattern(const std::string& pattern) override { inner_->set_pattern(pattern); }
  void set_formatter(std::unique_ptr<spdlog::formatter> formatter) override {
    inner_->set_formatter(std::move(formatter));
  }

 private:
  spdlog::sink_ptr inner_;
  std::mutex mutex_;
  std::unordered_map<std::string, std::size_t> counts_;
};

}  // namespace

std::string_view RepeatedGpuLineKind(std::string_view message) {
  // "Vulkan IssueDraw failed at <stage> (prim_type=...": one kind per stage.
  constexpr std::string_view kDrawFailed = "Vulkan IssueDraw failed at ";
  if (message.substr(0, kDrawFailed.size()) == kDrawFailed) {
    const std::size_t end = message.find(' ', kDrawFailed.size());
    return message.substr(0, end);
  }
  constexpr std::string_view kPresentFailed = "XELOG_GPU PRESENT: BeginSubmission FAILED";
  if (message.substr(0, kPresentFailed.size()) == kPresentFailed) {
    return message.substr(0, kPresentFailed.size());
  }
  const std::size_t start = message.find(kQualcommWarningPrefix);
  if (start == std::string_view::npos) {
    return {};
  }
  std::size_t end = start + kQualcommWarningPrefix.size();
  while (end < message.size() && std::isdigit(static_cast<unsigned char>(message[end]))) {
    ++end;
  }
  return message.substr(start, end - start);
}

void InstallVulkanLogFilter() {
  const rex::LogCategoryId gpu = rex::log::gpu();
  const std::shared_ptr<spdlog::logger> logger = rex::GetLogger(gpu);
  if (!logger) {
    return;
  }
  const std::vector<spdlog::sink_ptr> sinks = logger->sinks();
  for (const spdlog::sink_ptr& sink : sinks) {
    if (!sink || std::dynamic_pointer_cast<RepeatedWarningFilterSink>(sink)) {
      continue;
    }
    rex::RemoveSink(gpu, sink);
    rex::AddSink(gpu, std::make_shared<RepeatedWarningFilterSink>(sink));
  }
}

}  // namespace fm4_static_recomp
