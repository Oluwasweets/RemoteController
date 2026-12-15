cmake_minimum_required(VERSION 3.18)
project(psremote C)

set(CMAKE_C_STANDARD 11)

# Vendored sources (see third_party/*/ for licences).
get_filename_component(TP "${CMAKE_CURRENT_SOURCE_DIR}/../../../../third_party" ABSOLUTE)
set(CHIAKI "${TP}/chiaki-ng/lib")
set(GEN "${CMAKE_CURRENT_SOURCE_DIR}/generated")

if(NOT EXISTS "${GEN}/takion.pb.c")
	message(FATAL_ERROR "Missing ${GEN}/takion.pb.c — generate it from ${CHIAKI}/protobuf/takion.proto (see README.md)")
endif()

# ---- gf-complete + jerasure (FEC used by the Takion stream) ----
add_library(gf_complete STATIC
		${TP}/gf-complete/src/gf.c
		${TP}/gf-complete/src/gf_wgen.c
		${TP}/gf-complete/src/gf_w4.c
		${TP}/gf-complete/src/gf_w8.c
		${TP}/gf-complete/src/gf_w16.c
		${TP}/gf-complete/src/gf_w32.c
		${TP}/gf-complete/src/gf_w64.c
		${TP}/gf-complete/src/gf_w128.c
		${TP}/gf-complete/src/gf_rand.c
		${TP}/gf-complete/src/gf_general.c
		${TP}/gf-complete/src/gf_cpu.c)
target_include_directories(gf_complete PUBLIC ${TP}/gf-complete/include)

add_library(jerasure STATIC
		${TP}/jerasure/src/galois.c
		${TP}/jerasure/src/jerasure.c
		${TP}/jerasure/src/reed_sol.c
		${TP}/jerasure/src/cauchy.c
		${TP}/jerasure/src/liberation.c)
target_include_directories(jerasure PUBLIC ${TP}/jerasure/include)
target_link_libraries(jerasure gf_complete)

# ---- nanopb runtime + generated Takion messages ----
add_library(nanopb STATIC
		${TP}/nanopb/pb_common.c
		${TP}/nanopb/pb_encode.c
		${TP}/nanopb/pb_decode.c
		${GEN}/takion.pb.c)
target_include_directories(nanopb PUBLIC ${TP}/nanopb ${GEN})
target_compile_definitions(nanopb PUBLIC PB_C99_STATIC_ASSERT)

# ---- chiaki-lib, local-network subset (no PSN-internet holepunch, no audio/video decoders) ----
set(CHIAKI_LIB_ENABLE_OPUS 0)
set(CHIAKI_LIB_ENABLE_PI_DECODER 0)
set(CHIAKI_LIB_ENABLE_FFMPEG_DECODER 0)
configure_file(${CHIAKI}/config.h.in ${CMAKE_CURRENT_BINARY_DIR}/chiaki-config/chiaki/config.h)

set(CHIAKI_SOURCES
		common.c sock.c session.c thread.c base64.c http.c log.c ctrl.c rpcrypt.c takion.c
		senkusha.c streamconnection.c ecdh.c launchspec.c random.c gkcrypt.c audio.c
		audioreceiver.c audiosender.c videoreceiver.c frameprocessor.c packetstats.c
		discovery.c congestioncontrol.c stoppipe.c reorderqueue.c discoveryservice.c
		feedback.c feedbacksender.c controller.c takionsendbuffer.c time.c fec.c regist.c
		orientation.c bitstream.c remote/rudp.c remote/rudpsendbuffer.c)
list(TRANSFORM CHIAKI_SOURCES PREPEND "${CHIAKI}/src/")

add_library(chiaki STATIC ${CHIAKI_SOURCES} holepunch_stub.c)
target_include_directories(chiaki PUBLIC ${CHIAKI}/include ${CMAKE_CURRENT_BINARY_DIR}/chiaki-config)
target_compile_options(chiaki PRIVATE -Wno-unused-function -Wno-unused-variable)
target_compile_definitions(chiaki PRIVATE PSREMOTE_NO_AIA) # see third_party/chiaki-ng/VERSION.txt

find_package(openssl REQUIRED CONFIG)
target_link_libraries(chiaki nanopb jerasure openssl::crypto)

# ---- JNI bridge ----
add_library(psremote SHARED psremote-jni.c)
find_library(LOG_LIB log)
target_link_libraries(psremote chiaki ${LOG_LIB})
target_link_options(psremote PRIVATE "-Wl,-z,max-page-size=16384")
