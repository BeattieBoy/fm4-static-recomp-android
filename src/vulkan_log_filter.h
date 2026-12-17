// Copyright (c) 2026, i2kiselev
// BSD 3-Clause License: see LICENSE in the repository root.
#pragma once

#include <cstddef>
#include <string>
#include <string_view>

namespace fm4_static_recomp {

// Lines the GPU log repeats thousands of times a second, which fill the 5 MB
// log file in seconds: it then rotates and drops start-up (the GPU driver
// chosen, the device) and the first error from the file Export Log shares.
// - Qualcomm's own Vulkan driver's performance hints (VKDBGUTILWARN003...).
// - After the GPU is lost (VK_ERROR_DEVICE_LOST), every draw and present that
//   fails to begin a submission.
// Keeps the first few of each kind in the GPU log, then one line saying the
// rest are left out.
inline constexpr std::size_t kRepeatedVulkanWarningsKept = 5;

// The kind of repeated GPU line ("VKDBGUTILWARN003",
// "Vulkan IssueDraw failed at begin_submission") a log line is, or empty.
std::string_view RepeatedGpuLineKind(std::string_view message);

// Wraps the GPU category's log sinks (call once logging is up, before the
// Vulkan instance is created).
void InstallVulkanLogFilter();

}  // namespace fm4_static_recomp
