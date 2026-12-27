// The Brick's PowerHandler watches the power key and runs NextUI's suspend. On Android the system owns the power key
// and sleep (SDL pauses the reader when the screen goes off), so this keeps the interface and does nothing.
#include "power_handler.h"

#include <utility>

PowerHandler::PowerHandler() = default;
PowerHandler::~PowerHandler() = default;
bool PowerHandler::start() { return true; }
void PowerHandler::stop() {}
void PowerHandler::setErrorCallback(ErrorCallback callback) { m_errorCallback = std::move(callback); }
void PowerHandler::setSleepModeCallback(SleepModeCallback callback) { m_sleepModeCallback = std::move(callback); }
void PowerHandler::setPreSleepCallback(PreSleepCallback callback) { m_preSleepCallback = std::move(callback); }
