/*
 * Copyright (C) 2011 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the me.
 */

#ifndef ANDROID_AUDIO_EFFECT_H
#define ANDROID_AUDIO_EFFECT_H

#include <stdint.h>
#include <sys/cdefs.h>
#include <sys/types.h>

__BEGIN_DECLS

#define AUDIO_EFFECT_LIBRARY_INFO_SYM AELI
#define AUDIO_EFFECT_LIBRARY_INFO_SYM_AS_STR "AELI"

typedef struct effect_uuid_s {
    uint32_t timeLow;
    uint16_t timeMid;
    uint16_t timeMaxAndVersion;
    uint16_t clockSeq;
    uint8_t node[6];
} effect_uuid_t;

typedef struct effect_descriptor_s {
    effect_uuid_t type;
    effect_uuid_t uuid;
    uint32_t apiVersion;
    uint32_t flags;
    uint16_t cpuLoad;
    uint16_t memoryUsage;
    char name[64];
    char implementor[64];
} effect_descriptor_t;

#define EFFECT_FLAG_TYPE_MASK           0x00000007
#define EFFECT_FLAG_TYPE_INSERT         0x00000000
#define EFFECT_FLAG_TYPE_AUXILIARY      0x00000001
#define EFFECT_FLAG_TYPE_REPLACE        0x00000002
#define EFFECT_FLAG_TYPE_PRE_PROC       0x00000003
#define EFFECT_FLAG_TYPE_POST_PROC      0x00000004

#define EFFECT_FLAG_INSERT_MASK         0x00000030
#define EFFECT_FLAG_INSERT_ANY          0x00000000
#define EFFECT_FLAG_INSERT_FIRST        0x00000010
#define EFFECT_FLAG_INSERT_LAST         0x00000020
#define EFFECT_FLAG_INSERT_EXCLUSIVE    0x00000030

#define EFFECT_FLAG_VOLUME_MASK         0x00000E00
#define EFFECT_FLAG_VOLUME_CTRL         0x00000800
#define EFFECT_FLAG_VOLUME_IND          0x00000200
#define EFFECT_FLAG_VOLUME_NONE         0x00000000

#define EFFECT_FLAG_DEVICE_MASK         0x00006000
#define EFFECT_FLAG_DEVICE_IND          0x00002000

#define EFFECT_FLAG_OFFLOAD_SUPPORTED   0x00010000

typedef struct buffer_config_s {
    size_t frameCount;
    union {
        void* raw;
        int16_t* s16;
        float* f32;
    };
    uint32_t samplingRate;
    uint8_t dir;
    uint8_t format;
    uint8_t accessMode;
    uint16_t mask;
    uint32_t bufferSize;
} buffer_config_t;

#define EFFECT_BUFFER_ACCESS_WRITE      0
#define EFFECT_BUFFER_ACCESS_ACCUMULATE 1

#define AUDIO_FORMAT_PCM_16_BIT         1
#define AUDIO_FORMAT_PCM_FLOAT          3

typedef struct buffer_s {
    size_t frameCount;
    union {
        void* raw;
        int16_t* s16;
        float* f32;
    };
} audio_buffer_t;

typedef struct effect_config_s {
    buffer_config_t inputCfg;
    buffer_config_t outputCfg;
} effect_config_t;

typedef int32_t (*effect_process_t)(
        struct effect_interface_s** self,
        audio_buffer_t* inBuffer,
        audio_buffer_t* outBuffer);

typedef int32_t (*effect_command_t)(
        struct effect_interface_s** self,
        uint32_t cmdCode,
        uint32_t cmdSize,
        void* pCmdData,
        uint32_t* replySize,
        void* pReplyData);

typedef int32_t (*effect_get_descriptor_t)(
        struct effect_interface_s** self,
        effect_descriptor_t* pDescriptor);

struct effect_interface_s {
    effect_process_t process;
    effect_command_t command;
    effect_get_descriptor_t get_descriptor;
    effect_process_t process_reverse;
};

typedef struct effect_interface_s** effect_handle_t;

enum effect_command_e {
    EFFECT_CMD_INIT                 = 0,
    EFFECT_CMD_SET_CONFIG           = 1,
    EFFECT_CMD_RESET                = 2,
    EFFECT_CMD_ENABLE               = 3,
    EFFECT_CMD_DISABLE              = 4,
    EFFECT_CMD_SET_PARAM            = 5,
    EFFECT_CMD_GET_PARAM            = 6,
    EFFECT_CMD_SET_DEVICE           = 7,
    EFFECT_CMD_SET_VOLUME           = 8,
    EFFECT_CMD_SET_AUDIO_MODE       = 9,
    EFFECT_CMD_GET_CONFIG           = 10
};

typedef struct audio_effect_library_s {
    uint32_t tag;
    uint32_t version;
    const char* name;
    const char* implementor;
    int32_t (*create_effect)(
            const effect_uuid_t* uuid,
            int32_t sessionId,
            int32_t ioId,
            effect_handle_t* pHandle);
    int32_t (*release_effect)(effect_handle_t handle);
    int32_t (*get_descriptor)(
            const effect_uuid_t* uuid,
            effect_descriptor_t* pDescriptor);
} audio_effect_library_t;

__END_DECLS

#endif // ANDROID_AUDIO_EFFECT_H
