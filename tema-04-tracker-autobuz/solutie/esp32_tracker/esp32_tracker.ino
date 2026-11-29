#include "config.h"
#include "connection.h"

#include <cstring>
#include <freertos/FreeRTOS.h>
#include <freertos/queue.h>
#include <freertos/task.h>

enum class TrackerState {
    Far,
    Near,
    AtStop
};

static QueueHandle_t stateQueue;

void command_received(const char* text) {
    TrackerState state;

    if (strcmp(text, "DEPARTE") == 0) {
        state = TrackerState::Far;
    } else if (strcmp(text, "APROAPE") == 0) {
        state = TrackerState::Near;
    } else if (strcmp(text, "LA_STATIE") == 0) {
        state = TrackerState::AtStop;
    } else {
        return;
    }

    xQueueOverwrite(stateQueue, &state);
    Serial.printf("Stare primită din Java: %s\n", text);
}

static void ledTask(void*) {
    TrackerState state = TrackerState::Far;
    bool ledOn = false;

    for (;;) {
        xQueueReceive(stateQueue, &state, 0);

        if (state == TrackerState::Near) {
            ledOn = !ledOn;
        } else {
            ledOn = state == TrackerState::AtStop;
        }

        digitalWrite(LED_PIN, ledOn ? LOW : HIGH);
        vTaskDelay(pdMS_TO_TICKS(250));
    }
}
static TaskHandle_t buttonTaskHandle = nullptr;

static void IRAM_ATTR onBootPressed() {
    BaseType_t higherPriorityTaskWoken = pdFALSE;
    vTaskNotifyGiveFromISR(buttonTaskHandle, &higherPriorityTaskWoken);
    if (higherPriorityTaskWoken == pdTRUE) {
        portYIELD_FROM_ISR();
    }
}

static void buttonTask(void*) {
    for (;;) {
        ulTaskNotifyTake(pdTRUE, portMAX_DELAY);

        if (mqtt_publish("confirm", "URCAT")) {
            Serial.println("BOOT apăsat. Confirmare predată clientului MQTT.");
        } else {
            Serial.println("Confirmarea MQTT nu a putut fi trimisă.");
        }

        vTaskDelay(pdMS_TO_TICKS(200));
        ulTaskNotifyTake(pdTRUE, 0);
    }
}
void setup() {
    Serial.begin(115200);
    pinMode(LED_PIN, OUTPUT);
    digitalWrite(LED_PIN, HIGH);

    stateQueue = xQueueCreate(1, sizeof(TrackerState));
    if (stateQueue == nullptr) {
        Serial.println("Nu am putut crea coada pentru LED.");
        return;
    }

    if (xTaskCreate(ledTask, "tracker-led", 2048, nullptr, 1, nullptr) != pdPASS) {
        Serial.println("Nu am putut porni taskul LED.");
        return;
    }

    wifi_connect();
    mqtt_start();
    if (xTaskCreate(buttonTask, "tracker-button", 3072, nullptr, 1,
                &buttonTaskHandle) != pdPASS) {
    Serial.println("Nu am putut porni taskul pentru BOOT.");
    return;
}

pinMode(BUTTON_PIN, INPUT_PULLUP);
attachInterrupt(digitalPinToInterrupt(BUTTON_PIN), onBootPressed, FALLING);
}

void loop() {
    delay(1000);
}