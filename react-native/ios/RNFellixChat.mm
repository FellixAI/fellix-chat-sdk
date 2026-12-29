#import "RNFellixChat.h"

#if __has_include(<FellixReactNative/FellixReactNative-Swift.h>)
#import <FellixReactNative/FellixReactNative-Swift.h>
#else
#import "FellixReactNative-Swift.h"
#endif

@implementation RNFellixChat {
  RNFellixChatAdapter *_adapter;
}

RCT_EXPORT_MODULE(FellixChat)

- (std::shared_ptr<facebook::react::TurboModule>)getTurboModule:(const facebook::react::ObjCTurboModule::InitParams &)params
{
  return std::make_shared<facebook::react::NativeFellixChatSpecJSI>(params);
}

- (void)run:(void (^)(RNFellixChatAdapter *adapter, NSError **error))work
    resolve:(RCTPromiseResolveBlock)resolve
     reject:(RCTPromiseRejectBlock)reject
{
  __weak RNFellixChat *weakSelf = self;
  dispatch_async(dispatch_get_main_queue(), ^{
    RNFellixChat *module = weakSelf;
    if (module == nil) return;
    if (module->_adapter == nil) {
      module->_adapter = [[RNFellixChatAdapter alloc]
          initOnUnread:^(NSInteger count) { [weakSelf emitOnUnreadCountChange:@{@"count" : @(count)}]; }
          onLink:^(NSString *url) { [weakSelf emitOnLink:@{@"url" : url}]; }
          onUserJwtNeeded:^(NSString *id) { [weakSelf emitOnUserJwtNeeded:@{@"id" : id}]; }];
    }
    NSError *error = nil;
    work(module->_adapter, &error);
    if (error != nil) {
      reject(error.userInfo[@"code"] ?: @"unknown", error.localizedDescription, error);
    } else {
      resolve(nil);
    }
  });
}

- (void)invalidate
{
  RNFellixChatAdapter *adapter = _adapter;
  dispatch_async(dispatch_get_main_queue(), ^{ [adapter stop]; });
}

- (void)configure:(NSString *)key options:(NSDictionary *)options resolve:(RCTPromiseResolveBlock)resolve reject:(RCTPromiseRejectBlock)reject
{
  [self run:^(RNFellixChatAdapter *adapter, NSError **error) { [adapter configure:key options:options error:error]; }
      resolve:resolve
       reject:reject];
}

- (void)login:(NSString *)userJwt resolve:(RCTPromiseResolveBlock)resolve reject:(RCTPromiseRejectBlock)reject
{
  [self run:^(RNFellixChatAdapter *adapter, NSError **error) { [adapter login:userJwt error:error]; } resolve:resolve reject:reject];
}

- (void)logout:(RCTPromiseResolveBlock)resolve reject:(RCTPromiseRejectBlock)reject
{
  [self run:^(RNFellixChatAdapter *adapter, NSError **error) { [adapter logoutAndReturnError:error]; } resolve:resolve reject:reject];
}

- (void)setAttributes:(NSDictionary *)attributes resolve:(RCTPromiseResolveBlock)resolve reject:(RCTPromiseRejectBlock)reject
{
  [self run:^(RNFellixChatAdapter *adapter, NSError **error) { [adapter setAttributes:attributes error:error]; }
      resolve:resolve
       reject:reject];
}

- (void)track:(NSString *)name resolve:(RCTPromiseResolveBlock)resolve reject:(RCTPromiseRejectBlock)reject
{
  [self run:^(RNFellixChatAdapter *adapter, NSError **error) { [adapter track:name error:error]; } resolve:resolve reject:reject];
}

- (void)setLanguage:(NSString *)language resolve:(RCTPromiseResolveBlock)resolve reject:(RCTPromiseRejectBlock)reject
{
  [self run:^(RNFellixChatAdapter *adapter, NSError **error) { [adapter setLanguage:language error:error]; } resolve:resolve reject:reject];
}

- (void)setAppearance:(NSString *)appearance resolve:(RCTPromiseResolveBlock)resolve reject:(RCTPromiseRejectBlock)reject
{
  [self run:^(RNFellixChatAdapter *adapter, NSError **error) { [adapter setAppearance:appearance error:error]; }
      resolve:resolve
       reject:reject];
}

- (void)present:(NSDictionary *)destination resolve:(RCTPromiseResolveBlock)resolve reject:(RCTPromiseRejectBlock)reject
{
  [self run:^(RNFellixChatAdapter *adapter, NSError **error) { [adapter present:destination error:error]; } resolve:resolve reject:reject];
}

- (void)dismiss:(RCTPromiseResolveBlock)resolve reject:(RCTPromiseRejectBlock)reject
{
  [self run:^(RNFellixChatAdapter *adapter, NSError **error) { [adapter dismiss]; } resolve:resolve reject:reject];
}

- (void)setLauncherVisible:(BOOL)visible resolve:(RCTPromiseResolveBlock)resolve reject:(RCTPromiseRejectBlock)reject
{
  [self run:^(RNFellixChatAdapter *adapter, NSError **error) { [adapter setLauncherVisible:visible error:error]; }
      resolve:resolve
       reject:reject];
}

- (void)setLauncherBottomPadding:(double)padding resolve:(RCTPromiseResolveBlock)resolve reject:(RCTPromiseRejectBlock)reject
{
  [self run:^(RNFellixChatAdapter *adapter, NSError **error) { [adapter setLauncherBottomPadding:padding error:error]; }
      resolve:resolve
       reject:reject];
}

- (void)unreadCount:(RCTPromiseResolveBlock)resolve reject:(RCTPromiseRejectBlock)reject
{
  dispatch_async(dispatch_get_main_queue(), ^{ resolve(@(RNFellixChatAdapter.unreadCount)); });
}

- (void)setHandlesLinks:(BOOL)handles resolve:(RCTPromiseResolveBlock)resolve reject:(RCTPromiseRejectBlock)reject
{
  [self run:^(RNFellixChatAdapter *adapter, NSError **error) { [adapter setHandlesLinks:handles]; } resolve:resolve reject:reject];
}

- (void)setProvidesUserJwt:(BOOL)provides resolve:(RCTPromiseResolveBlock)resolve reject:(RCTPromiseRejectBlock)reject
{
  [self run:^(RNFellixChatAdapter *adapter, NSError **error) { [adapter setProvidesUserJwt:provides error:error]; }
      resolve:resolve
       reject:reject];
}

- (void)answerUserJwt:(NSString *)id userJwt:(NSString *)userJwt resolve:(RCTPromiseResolveBlock)resolve reject:(RCTPromiseRejectBlock)reject
{
  [self run:^(RNFellixChatAdapter *adapter, NSError **error) { [adapter answerUserJwt:id userJwt:userJwt]; } resolve:resolve reject:reject];
}

- (void)setPushToken:(NSString *)token resolve:(RCTPromiseResolveBlock)resolve reject:(RCTPromiseRejectBlock)reject
{
  [self run:^(RNFellixChatAdapter *adapter, NSError **error) { [adapter setPushToken:token error:error]; } resolve:resolve reject:reject];
}

- (void)showPush:(NSDictionary *)data title:(NSString *)title body:(NSString *)body resolve:(RCTPromiseResolveBlock)resolve reject:(RCTPromiseRejectBlock)reject
{
  resolve(@NO);
}

@end
